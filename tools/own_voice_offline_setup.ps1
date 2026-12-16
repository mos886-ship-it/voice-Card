# Run from the repository root. Does not install an APK or touch user recordings.
$ErrorActionPreference = 'Stop'
$cache = Join-Path (Get-Location) 'build/own-voice'
$upstream = Join-Path $cache 'upstream'
$revision = '35738304b31c425cc08fb5405372fedfd6531b3b'
New-Item -ItemType Directory -Force "$cache/models" | Out-Null
if (!(Test-Path "$upstream/.git")) {
    git clone --no-checkout https://github.com/Danmoreng/qwen3-tts-android.git $upstream
    if ($LASTEXITCODE) { throw 'clone failed' }
}
git -C $upstream checkout --detach $revision
if ($LASTEXITCODE) { throw 'checkout failed' }
git -C $upstream submodule update --init --recursive
if ($LASTEXITCODE) { throw 'submodule failed' }
$native = "$upstream/external/qwen3-tts.cpp"
$patch = Join-Path (Get-Location) 'voice-engine/speaker-embedding-binary.patch'
git -C $native apply --reverse --check $patch 2>$null
if ($LASTEXITCODE) {
    git -C $native apply $patch
    if ($LASTEXITCODE) { throw 'native embedding patch failed' }
}
$manifest = Get-Content voice-engine/models.json -Raw | ConvertFrom-Json
foreach ($entry in $manifest.files) {
    $target = Join-Path "$cache/models" $entry.name
    if (!(Test-Path $target)) {
        $partial = "$target.partial"
        curl.exe -fL --retry 2 -o $partial "https://huggingface.co/$($manifest.repository)/resolve/$($manifest.revision)/$($entry.name)"
        if ($LASTEXITCODE) { throw "download failed $($entry.name)" }
        if ((Get-Item $partial).Length -ne $entry.bytes -or (Get-FileHash $partial -Algorithm SHA256).Hash -ne $entry.sha256) { throw 'download integrity failed' }
        Move-Item -LiteralPath $partial -Destination $target
    }
    if ((Get-Item $target).Length -ne $entry.bytes -or (Get-FileHash $target -Algorithm SHA256).Hash -ne $entry.sha256) { throw "integrity failed $($entry.name)" }
    [pscustomobject]@{ File=$entry.name; Bytes=$entry.bytes; SHA256='PASS' }
}
Write-Output "Model download bytes: $(($manifest.files | Measure-Object bytes -Sum).Sum)"
