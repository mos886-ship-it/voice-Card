# Requires a local simulation build and its instrumentation APK on the selected emulator.
param(
    [Parameter(Mandatory)][string]$Serial,
    [Parameter(Mandatory)][string]$Archive,
    [Parameter(Mandatory)][ValidatePattern('^[a-z]+$')][string]$Screen
)
$ErrorActionPreference = 'Stop'
$adb = Join-Path $env:LOCALAPPDATA 'Android\Sdk\platform-tools\adb.exe'
if ($Serial -notmatch '^emulator-[0-9]+$' -or
    (& $adb -s $Serial shell getprop ro.kernel.qemu) -ne '1') {throw 'Emulator required'}
if ((Get-FileHash -LiteralPath $Archive).Hash -ne '6915041D427F3357259910ED92C744C3FA0538C40ECB94C16FC4F8F7B9938189') {
    throw 'Unexpected preview archive'
}
Add-Type -AssemblyName System.Drawing
Add-Type -AssemblyName System.IO.Compression.FileSystem
$package = 'com.example.wristai.simulation'
& $adb -s $Serial shell run-as $package mkdir -p files
if ($LASTEXITCODE) {throw 'Cannot prepare simulation preview directory'}
$work = (New-Item -ItemType Directory -Force (Join-Path $env:TEMP 'f94b-v2-reference')).FullName
$output = (New-Item -ItemType Directory -Force (Join-Path $PSScriptRoot '../交接/V2視覺驗收')).FullName
$zip = [IO.Compression.ZipFile]::OpenRead((Resolve-Path -LiteralPath $Archive).Path)
try {
    foreach ($name in 'index.html','logo-c1.png') {
        $entry = @($zip.Entries | Where-Object { $_.Name -ceq $name })
        if ($entry.Count -ne 1) {throw "Expected one $name"}
        $path = Join-Path $work $name
        [IO.Compression.ZipFileExtensions]::ExtractToFile($entry[0],$path,$true)
        & $adb -s $Serial push $path "/data/local/tmp/f94b-$name"
        if ($LASTEXITCODE) {throw 'Preview copy failed'}
        & $adb -s $Serial shell run-as $package cp "/data/local/tmp/f94b-$name" "files/f94b-$name"
        if ($LASTEXITCODE) {throw 'Simulation build required'}
    }
} finally { $zip.Dispose() }
$log = & $adb -s $Serial shell am instrument -w -e screen $Screen -e class com.example.wristai.V2VisualTest "$package.test/androidx.test.runner.AndroidJUnitRunner"
if (($log -join ' ') -notmatch 'OK \(1 test\)' -or ($log -join ' ') -match 'IGNORED|INSTRUMENTATION_FAILED|FAILURES') {
    throw "Visual test failed for $Screen"
}
$parts = switch ($Screen) {
    'today' { '','-end','-fan' }
    'care' { '','-400','-800','-end' }
    'caregroup' { '','-400','-800','-end' }
    'dinner' { '','-400','-800','-end' }
    'dinnergroup' { '','-400','-800','-1200','-1600','-2000','-end' }
    'family' { '','-400','-800','-end' }
    'familyme' { '','-400','-800','-end' }
    'golf' { '','-400','-800','-end' }
    'golfgroup' { '','-400','-800','-1200','-1600','-2000','-2400','-2800','-3200','-end' }
    'ball' { '','-400','-800','-end' }
    'ballgroup' { '','-400','-800','-1200','-1600','-end' }
    'hiking' { '','-350','-700','-end' }
    'hikinggroup' { '','-400','-800','-1200','-1600','-end' }
    'ride' { '','-400','-800','-1200','-1600','-end' }
    'ridegroup' { '','-400','-800','-1200','-1600','-end' }
    'activity' { '','-400','-800','-1200','-1600','-2000','-2400','-2800','-3200','-end' }
    'initiate' { '','-350','-700','-1000','-1200','-end' }
    'grouphome' { '','-400','-800','-1200','-1450','-end' }
    'join' { '','-120','-end' }
    'create' { '','-380','-end' }
    'directvoice' { '' }
    'directvideo' { '' }
    'videocall' { '' }
    'voicecall' { '' }
    'chatroom' { '' }
    'chat' { '','-380','-760','-end' }
    'friends' { '','-380','-760','-1140','-end' }
    'groups' { '','-380','-760','-end' }
    'bulletin' { '','-380','-770','-1150','-end' }
    'suggest' { '','-358','-730','-1080','-1410','-1740','-2020','-end' }
    default { '','-end' }
}
foreach ($part in $parts) {
    $out = New-Object Drawing.Bitmap 762,640
    $graphics = [Drawing.Graphics]::FromImage($out)
    try {
        $graphics.Clear([Drawing.Color]::Gray)
        $x = 0
        foreach ($mode in 'reference','native') {
            $name = "$Screen-$mode$part.png"
            $path = Join-Path $work $name
            $proc = Start-Process -FilePath $adb -ArgumentList "-s $Serial exec-out run-as $package cat files/$name" -RedirectStandardOutput $path -PassThru -Wait -WindowStyle Hidden
            if ($proc.ExitCode) {throw "No capture for $name"}
            $img = [Drawing.Image]::FromFile($path)
            try {
                if ($x -eq 0) { $size = $img.Size }
                elseif ($img.Size -ne $size) {throw 'Mismatched capture sizes'}
                $graphics.DrawImage($img,$x,0,376,640)
            } finally { $img.Dispose() }
            $x += 386
        }
        $out.Save((Join-Path $output "$Screen$part.png"),[Drawing.Imaging.ImageFormat]::Png)
    } finally { $graphics.Dispose(); $out.Dispose() }
}
