# Export narration lines to 48kHz mono WAV with the built-in Windows speech engine.
# Keep this file ASCII-only: Windows PowerShell 5.1 reads .ps1 without BOM as ANSI.
param(
  [string]$Timeline,
  [string]$OutDir
)
$ErrorActionPreference = 'Stop'
Add-Type -AssemblyName System.Speech

$root = Split-Path -Parent $PSScriptRoot
if (-not $Timeline) { $Timeline = Join-Path $root 'timeline.json' }
if (-not $OutDir) { $OutDir = Join-Path $root 'build\audio\vo' }

$tl = Get-Content -LiteralPath $Timeline -Raw -Encoding UTF8 | ConvertFrom-Json
New-Item -ItemType Directory -Force -Path $OutDir | Out-Null

$synth = New-Object System.Speech.Synthesis.SpeechSynthesizer
$voice = $synth.GetInstalledVoices() | Where-Object { $_.VoiceInfo.Name -like "*$($tl.voice)*" } | Select-Object -First 1
if ($null -eq $voice) { throw "未找到语音：$($tl.voice)" }
$synth.SelectVoice($voice.VoiceInfo.Name)
$synth.Rate = [int]$tl.voiceRate
$synth.Volume = 100
$fmt = New-Object System.Speech.AudioFormat.SpeechAudioFormatInfo(48000, [System.Speech.AudioFormat.AudioBitsPerSample]::Sixteen, [System.Speech.AudioFormat.AudioChannel]::Mono)

foreach ($line in $tl.narration) {
  $file = Join-Path $OutDir ($line.id + '.wav')
  $synth.SetOutputToWaveFile($file, $fmt)
  $synth.Speak([string]$line.text)
  Write-Output ("{0}  {1}  {2}" -f $line.id, $line.text, $file)
}
$synth.SetOutputToNull()
$synth.Dispose()
