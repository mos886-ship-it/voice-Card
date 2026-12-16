param(
    [Parameter(Mandatory=$true)][string]$Embedding,
    [Parameter(Mandatory=$true)][string]$OutputDirectory,
    [string]$OwnerId = 'local-synthetic-test',
    [string]$PackId = 'synthetic-probe',
    [long]$Version = 1
)
$ErrorActionPreference = 'Stop'
if ($Version -lt 1 -or !$OwnerId.Trim() -or !$PackId.Trim()) { throw 'Invalid identity or version' }
$source = Get-Item -LiteralPath $Embedding
if ($source.Length -ne 4096) { throw 'This runtime requires exactly 1024 float32 speaker values' }
$bytes = [IO.File]::ReadAllBytes($source.FullName)
for ($offset = 0; $offset -lt $bytes.Length; $offset += 4) {
    $value = [BitConverter]::ToSingle($bytes, $offset)
    if ([single]::IsNaN($value) -or [single]::IsInfinity($value)) { throw 'Non-finite speaker embedding value' }
}
New-Item -ItemType Directory -Force $OutputDirectory | Out-Null
$output = (Resolve-Path -LiteralPath $OutputDirectory).Path
if (Test-Path "$output/profile.json") { throw 'Choose a new output directory; an existing package is never overwritten' }
Copy-Item -LiteralPath $source.FullName -Destination "$output/speaker.bin"
$hash = (Get-FileHash "$output/speaker.bin" -Algorithm SHA256).Hash.ToLowerInvariant()
$descriptor = [ordered]@{
    schemaVersion=1; packId=$PackId; ownerId=$OwnerId; version=$Version
    modelId='qwen3-tts-0.6b-base-q4km-b7ee2e8'; languages=@('zh','en','ko')
    files=@([ordered]@{name='speaker.bin';bytes=4096;sha256=$hash}); referenceIncluded=$false
}
$descriptor | ConvertTo-Json -Depth 5 | Set-Content -Encoding utf8 "$output/profile.json"
Compress-Archive -Path "$output/profile.json","$output/speaker.bin" -DestinationPath "$output/voice-pack.zip"
Get-Item "$output/profile.json","$output/speaker.bin","$output/voice-pack.zip" | Select-Object Name,Length
