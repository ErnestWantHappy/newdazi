param(
    [ValidateSet('setup','stills','sample','preview','full','audio','compose','qa','package')]
    [string]$Mode = 'stills',
    [int]$TimeoutSeconds = 1200,
    [int]$Width = 1920,
    [int]$Workers = 2,
    [string]$Shots = ''
)

$ErrorActionPreference = 'Stop'
$projectRoot = Split-Path -Parent $PSScriptRoot
$logRoot = Join-Path $projectRoot 'build/logs'
New-Item -ItemType Directory -Path $logRoot -Force | Out-Null
$timestamp = Get-Date -Format 'yyyyMMdd-HHmmss'
$stdoutPath = Join-Path $logRoot ($Mode + '-' + $timestamp + '.log')
$stderrPath = Join-Path $logRoot ($Mode + '-' + $timestamp + '.err.log')
$nodePath = (Get-Command node).Source
$pythonPath = (Get-Command python).Source
$commandPath = $nodePath
$arguments = @('scripts/render.mjs','--mode',$Mode,'--width',$Width,'--workers',$Workers)
if ($Shots) { $arguments += @('--shots',$Shots) }
if ($Mode -eq 'setup') {
    $commandPath = $pythonPath
    $arguments = @('-X','utf8','scripts/install.py')
}
if ($Mode -in @('audio','compose','qa','package')) {
    $commandPath = $pythonPath
    $arguments = @('-X','utf8',('scripts/' + $Mode + '.py'))
}
$env:PYTHONUTF8 = '1'
$env:PYTHONUNBUFFERED = '1'
$process = Start-Process -FilePath $commandPath -ArgumentList $arguments -WorkingDirectory $projectRoot -PassThru -WindowStyle Hidden -RedirectStandardOutput $stdoutPath -RedirectStandardError $stderrPath
$statusPath = Join-Path $logRoot 'active-job.json'
@{ pid = $process.Id; mode = $Mode; started = (Get-Date).ToString('o'); timeoutSeconds = $TimeoutSeconds; stdout = $stdoutPath; stderr = $stderrPath } | ConvertTo-Json | Set-Content -LiteralPath $statusPath -Encoding UTF8
Write-Output ('STARTED pid=' + $process.Id + ' mode=' + $Mode)
Write-Output ('LOG ' + $stdoutPath)
$clock = [System.Diagnostics.Stopwatch]::StartNew()
while (-not $process.HasExited) {
    if ($clock.Elapsed.TotalSeconds -ge $TimeoutSeconds) {
        & taskkill.exe /PID $process.Id /T /F | Out-Null
        throw ('Hard timeout after ' + $TimeoutSeconds + ' seconds. Log ' + $stdoutPath)
    }
    Start-Sleep -Seconds 2
    $process.Refresh()
}
$process.WaitForExit()
$exitCode = $process.ExitCode
Write-Output ('FINISHED exit=' + $exitCode + ' seconds=' + [math]::Round($clock.Elapsed.TotalSeconds, 1))
Get-Content -LiteralPath $stdoutPath -Encoding UTF8 -Tail 12
if (Test-Path -LiteralPath $stderrPath) { Get-Content -LiteralPath $stderrPath -Encoding UTF8 -Tail 8 }
if ($exitCode -ne 0) { throw ('Command failed with exit ' + $exitCode) }
