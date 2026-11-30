[CmdletBinding()]
param(
    [string]$WorkerDirectory = (Join-Path $env:USERPROFILE 'dylan-worker'),
    [string]$PythonExecutable = 'py',
    [string[]]$CudaBin = @(),
    [switch]$Configure,
    [switch]$RegisterAtLogon
)

$ErrorActionPreference = 'Stop'
$WorkerDirectory = [IO.Path]::GetFullPath($WorkerDirectory)
New-Item -ItemType Directory -Path $WorkerDirectory -Force | Out-Null
$venv = Join-Path $WorkerDirectory 'venv'
$python = Join-Path $venv 'Scripts/python.exe'
if (-not (Test-Path -LiteralPath $python)) {
    $selector = @()
    if ($PythonExecutable -in @('py', 'py.exe')) { $selector = @('-3.12') }
    & $PythonExecutable @selector -c 'import sys; sys.exit(sys.version_info[:2] != (3, 12))'
    if ($LASTEXITCODE -ne 0) { throw '需要 Python 3.12，或以 -PythonExecutable 指定其路徑。' }
    & $PythonExecutable @selector -m venv $venv
    if ($LASTEXITCODE -ne 0) { throw '無法建立工作機的 Python 環境。' }
}
$packages = @('faster-whisper>=1.2,<2', 'opencc-python-reimplemented>=0.1.7,<0.2')
if (-not $CudaBin) { $packages += @('nvidia-cublas-cu12', 'nvidia-cudnn-cu12>=9,<10') }
& $python -m pip install @packages
if ($LASTEXITCODE -ne 0) { throw '無法安裝辨識套件。' }

foreach ($file in @('worker.py', 'workers.py')) {
    Copy-Item -LiteralPath (Join-Path $PSScriptRoot $file) -Destination $WorkerDirectory
}
$worker = Join-Path $WorkerDirectory 'worker.py'
$config = Join-Path $WorkerDirectory 'worker.json'
$workerArgs = @($worker, '--config', $config)
foreach ($directory in $CudaBin) {
    $workerArgs += @('--cuda-bin', (Resolve-Path -LiteralPath $directory).Path)
}
& $python @workerArgs --check-model
if ($LASTEXITCODE -ne 0) { throw 'CUDA 模型驗證失敗。確認 CUDA 12 cuBLAS 與 cuDNN 9 DLL 可載入後再重試。' }

if ($Configure -and -not (Test-Path -LiteralPath $config)) {
    & $python @workerArgs --configure
    if ($LASTEXITCODE -ne 0) { throw '工作機設定失敗。' }
}
if ($RegisterAtLogon) {
    if (-not (Test-Path -LiteralPath $config)) { throw '請先用 -Configure 完成工作機設定。' }
    $arguments = ($workerArgs | ForEach-Object { '"' + $_ + '"' }) -join ' '
    $pythonw = Join-Path $venv 'Scripts/pythonw.exe'
    $identity = [Security.Principal.WindowsIdentity]::GetCurrent().Name
    $action = New-ScheduledTaskAction -Execute $pythonw -Argument $arguments -WorkingDirectory $WorkerDirectory
    $trigger = New-ScheduledTaskTrigger -AtLogOn -User $identity
    $settings = New-ScheduledTaskSettingsSet -RestartCount 3 -RestartInterval (New-TimeSpan -Minutes 1) `
        -ExecutionTimeLimit ([TimeSpan]::Zero) -MultipleInstances IgnoreNew
    Register-ScheduledTask -TaskName 'Dylan ASR Worker' -Action $action -Trigger $trigger `
        -Settings $settings -User $identity -RunLevel Limited -Force | Out-Null
}
