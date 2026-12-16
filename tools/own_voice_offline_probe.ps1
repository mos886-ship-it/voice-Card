param(
    [string]$Serial = 'emulator-5554',
    [string]$Adb = "$env:LOCALAPPDATA/Android/Sdk/platform-tools/adb.exe",
    [int]$TimeoutSeconds = 600,
    [ValidateSet('full','stream')][string]$Mode = 'full'
)
# PowerShell 7.4+ preserves native stdout bytes for the WAV exports.
$ErrorActionPreference = 'Stop'
if ($Serial -notmatch '^emulator-[0-9]+$') { throw 'This tool is emulator-only. Physical installation requires separate user permission.' }
if ($PSVersionTable.PSVersion -lt [version]'7.4') { throw 'PowerShell 7.4+ required for binary WAV export' }
$out = Join-Path (Get-Location) ("build/own-voice/probe-" + (Get-Date -Format 'yyyyMMdd-HHmmss'))
New-Item -ItemType Directory -Force $out | Out-Null
function A { & $Adb -s $Serial @args }
if ((A shell settings get global airplane_mode_on).Trim() -ne '1') { throw 'Enable airplane mode on the emulator first' }
if ((A shell settings get global wifi_on).Trim() -ne '0') { throw 'Disable emulator Wi-Fi first' }
A shell am force-stop app.bluemagpie.voice.prototype | Out-Null
A shell am start -n app.bluemagpie.voice.prototype/app.bluemagpie.voice.ProbeActivity --es language en --es operation $Mode | Out-Null
$processId = ''
for ($attempt = 0; $attempt -lt 20 -and !$processId; $attempt++) {
    Start-Sleep -Milliseconds 500
    $processId = ('' + (A shell pidof app.bluemagpie.voice.prototype)).Trim()
}
if (!$processId) { throw 'Prototype process not started' }
$results = @()
foreach ($language in @('en','zh','ko')) {
    if ($language -ne 'en') {
        A shell am start --activity-single-top -n app.bluemagpie.voice.prototype/app.bluemagpie.voice.ProbeActivity --es language $language --es operation $Mode | Out-Null
    }
    $timer = [Diagnostics.Stopwatch]::StartNew()
    $maximumPssKiB = 0
    while ($true) {
        $log = A logcat -d --pid=$processId -s DylanOfflineVoice:V AndroidRuntime:E
        $log | Set-Content -Encoding utf8 "$out/raw.log"
        $memory = (A shell dumpsys meminfo app.bluemagpie.voice.prototype) -join "`n"
        if ($memory -match 'TOTAL PSS:\s+(\d+)') { $maximumPssKiB = [Math]::Max($maximumPssKiB, [int]$Matches[1]) }
        $done = $log | Select-String "CLIENT_DONE language=$language ms=(\d+)" | Select-Object -Last 1
        if ($done) {
            $first = $log | Select-String "CLIENT_PCM language=$language ms=(\d+)" | Select-Object -First 1
            if (!$first) { throw 'Completion without PCM is not a synthesis pass' }
            $chunks = @($log | Select-String "CHUNK language=$language ms=(\d+)")
            $maximumGap = 0L
            for ($index=1; $index -lt $chunks.Count; $index++) {
                $gap = [long]$chunks[$index].Matches[0].Groups[1].Value - [long]$chunks[$index-1].Matches[0].Groups[1].Value
                $maximumGap = [Math]::Max($maximumGap, $gap)
            }
            $results += [pscustomobject]@{ language=$language; mode=$(if($language -eq 'en'){'cold'}else{'warm'}); synthesisMode=$Mode; firstPcmMs=[long]$first.Matches[0].Groups[1].Value; completeMs=[long]$done.Matches[0].Groups[1].Value; sampledMaxPssKiB=$maximumPssKiB; chunkCount=$chunks.Count; maxChunkGapMs=$maximumGap }
            & $Adb -s $Serial exec-out run-as app.bluemagpie.voice.prototype cat "files/result-$language.wav" > "$out/$language.wav"
            break
        }
        if ($log -match "CLIENT_ERROR language=$language|FATAL EXCEPTION|synthesis failed") { throw "Synthesis failed. See $out/raw.log" }
        if ($timer.Elapsed.TotalSeconds -gt $TimeoutSeconds) { throw "No complete PCM within $TimeoutSeconds seconds. See $out/raw.log" }
        Start-Sleep -Seconds 3
    }
    $results | ConvertTo-Json | Set-Content -Encoding utf8 "$out/results.json"
    $results[-1] | Format-List
}
Write-Output "Artifacts: $out"
