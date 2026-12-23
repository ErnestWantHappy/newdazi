param(
  [ValidateSet('preview','full')][string]$Mode = 'preview',
  [switch]$SkipClips,
  [switch]$OnlyCompose,
  [switch]$Force,
  [int]$Parallel = 2
)

$ErrorActionPreference = 'Stop'
$promo = Split-Path -Parent $PSScriptRoot
$repo = Split-Path -Parent $promo
$build = Join-Path $promo 'build'
$logDir = Join-Path $repo '.local\tmp'
New-Item -ItemType Directory -Force -Path $logDir | Out-Null
New-Item -ItemType Directory -Force -Path $build | Out-Null

function Write-Step([string]$text) {
  $stamp = Get-Date -Format 'HH:mm:ss'
  Write-Host "[$stamp] $text"
}

$ffmpeg = (& python -c "import imageio_ffmpeg; print(imageio_ffmpeg.get_ffmpeg_exe())").Trim()
if ($LASTEXITCODE -ne 0 -or -not (Test-Path -LiteralPath $ffmpeg)) {
  throw 'ffmpeg not found via imageio_ffmpeg'
}
Write-Step "ffmpeg: $ffmpeg"

$timeline = Get-Content -LiteralPath (Join-Path $promo 'timeline.json') -Encoding UTF8 -Raw | ConvertFrom-Json
$shots = @($timeline.shots)
$transitions = @($timeline.transitions)

function Get-TransitionDuration([string]$from, [string]$to) {
  if (-not $from -or -not $to) { return 0.0 }
  $t = $transitions | Where-Object { $_.from -eq $from -and $_.to -eq $to } | Select-Object -First 1
  if ($null -eq $t) { throw "missing transition $from -> $to" }
  return [double]$t.duration
}

if ($Mode -eq 'preview') {
  $width = 960
  $height = 540
  $scale = 1.0
  $subframes = 2
  $crf = 13
  $maxPerClip = 900
} else {
  $width = 1920
  $height = 1080
  $scale = 1.5
  $subframes = 4
  $crf = 10
  $maxPerClip = 3600
}

$clipDir = Join-Path $build ('clips_' + $Mode)
New-Item -ItemType Directory -Force -Path $clipDir | Out-Null

if (-not $OnlyCompose) {
  $jobs = @()
  for ($i = 0; $i -lt $shots.Count; $i++) {
    $shot = $shots[$i]
    $prevT = 0.0
    $nextT = 0.0
    if ($i -gt 0) { $prevT = Get-TransitionDuration $shots[$i-1].id $shot.id }
    if ($i -lt $shots.Count - 1) { $nextT = Get-TransitionDuration $shot.id $shots[$i+1].id }
    $handleIn = $prevT / 2.0
    $handleOut = $nextT / 2.0
    $out = Join-Path $clipDir ($shot.id + '.mp4')
    $skip = $false
    if ((Test-Path -LiteralPath $out) -and -not $Force) {
      if ((Get-Item -LiteralPath $out).Length -gt 50000) { $skip = $true }
    }
    if ($skip) {
      Write-Step ("skip existing clip " + $shot.id)
      continue
    }
    $log = Join-Path $logDir ('promo_' + $Mode + '_' + $shot.id + '.log')
    $err = Join-Path $logDir ('promo_' + $Mode + '_' + $shot.id + '.err.log')
    $argList = @(
      'promo/render/capture.mjs', '--mode', 'clip',
      '--shot', $shot.id, '--out', $out,
      '--width', $width, '--height', $height,
      '--scale', $scale, '--subframes', $subframes,
      '--handle-in', $handleIn, '--handle-out', $handleOut,
      '--crf', $crf, '--ffmpeg', $ffmpeg
    )
    Write-Step ("start clip " + $shot.id + " handles in=" + $handleIn + " out=" + $handleOut + " log=" + $log)
    $proc = Start-Process -FilePath 'node' -ArgumentList $argList -WorkingDirectory $repo `
      -RedirectStandardOutput $log -RedirectStandardError $err -PassThru -WindowStyle Hidden
    $jobs += [pscustomobject]@{ Id = $shot.id; Proc = $proc; Start = Get-Date; Log = $log; Err = $err }
    while (($jobs | Where-Object { -not $_.Proc.HasExited }).Count -ge $Parallel) {
      Start-Sleep -Milliseconds 800
      foreach ($job in ($jobs | Where-Object { -not $_.Proc.HasExited })) {
        $elapsed = ((Get-Date) - $job.Start).TotalSeconds
        if ($elapsed -gt $maxPerClip) {
          Write-Step ("timeout clip " + $job.Id + " after " + [int]$elapsed + "s; killing")
          & taskkill /PID $job.Proc.Id /T /F | Out-Null
        }
      }
    }
  }
  while (($jobs | Where-Object { -not $_.Proc.HasExited }).Count -gt 0) {
    Start-Sleep -Milliseconds 800
    foreach ($job in ($jobs | Where-Object { -not $_.Proc.HasExited })) {
      $elapsed = ((Get-Date) - $job.Start).TotalSeconds
      if ($elapsed -gt $maxPerClip) {
        Write-Step ("timeout clip " + $job.Id + " after " + [int]$elapsed + "s; killing")
        & taskkill /PID $job.Proc.Id /T /F | Out-Null
      }
    }
  }
  $failed = @()
  foreach ($job in $jobs) {
    if (-not $job.Proc.HasExited) { $job.Proc.WaitForExit() }
    $job.Proc.Refresh()
    if ($job.Proc.ExitCode -ne 0) {
      $failed += $job.Id
      Write-Step ("FAILED clip " + $job.Id + " exit=" + $job.Proc.ExitCode)
      if (Test-Path -LiteralPath $job.Err) {
        Get-Content -LiteralPath $job.Err -Tail 20 | ForEach-Object { Write-Host ('  ' + $_) }
      }
    } else {
      $sizeMb = [math]::Round((Get-Item -LiteralPath (Join-Path $clipDir ($job.Id + '.mp4'))).Length / 1MB, 2)
      Write-Step ("done clip " + $job.Id + " " + $sizeMb + " MB")
    }
  }
  if ($failed.Count -gt 0) { throw ("clips failed: " + ($failed -join ', ')) }
}

if ($Mode -eq 'preview') {
  $outMain = Join-Path $build 'preview_540p.mp4'
  Write-Step 'compose preview'
  & python -X utf8 (Join-Path $PSScriptRoot 'compose.py') --mode preview --out $outMain --ffmpeg $ffmpeg --crf 20 --preset medium --letterbox 1
  if ($LASTEXITCODE -ne 0) { throw 'preview compose failed' }
} else {
  $outMain = Join-Path $build 'master_1080p_letterbox.mp4'
  Write-Step 'compose 1080p letterbox'
  & python -X utf8 (Join-Path $PSScriptRoot 'compose.py') --mode full --out $outMain --ffmpeg $ffmpeg --crf 16 --preset slow --letterbox 1
  if ($LASTEXITCODE -ne 0) { throw 'main compose failed' }
  $outClean = Join-Path $build 'master_1080p_clean.mp4'
  Write-Step 'compose 1080p clean'
  & python -X utf8 (Join-Path $PSScriptRoot 'compose.py') --mode full --out $outClean --ffmpeg $ffmpeg --crf 16 --preset slow --letterbox 0
  if ($LASTEXITCODE -ne 0) { throw 'clean compose failed' }
}

Write-Step ("ALL DONE " + $Mode)
