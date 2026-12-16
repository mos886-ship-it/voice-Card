param([Parameter(Mandatory=$true)][string]$OutputPath)
# Windows built-in synthesized voice only. No human reference recordings.
Add-Type -AssemblyName System.Speech
$speech = New-Object System.Speech.Synthesis.SpeechSynthesizer
try {
    $format = New-Object System.Speech.AudioFormat.SpeechAudioFormatInfo(24000, [System.Speech.AudioFormat.AudioBitsPerSample]::Sixteen, [System.Speech.AudioFormat.AudioChannel]::Mono)
    $speech.SetOutputToWaveFile([IO.Path]::GetFullPath($OutputPath), $format)
    $speech.Speak('This synthetic voice is for offline speech testing. Today we are making a new sentence in another language.')
} finally { $speech.Dispose() }
