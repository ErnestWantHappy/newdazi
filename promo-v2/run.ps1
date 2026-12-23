param([string]$Job='archive',[string]$Options='', [int]$Limit=120)
$ErrorActionPreference='Stop'
$logRoot=Join-Path $PSScriptRoot 'build/logs'
New-Item -ItemType Directory -Force -Path $logRoot | Out-Null
$log=Join-Path $logRoot ($Job+'-'+(Get-Date -Format 'MMdd-HHmmss'))
$env:PYTHONUTF8='1'
$env:PYTHONUNBUFFERED='1'
$binary='python'
$arguments="-X utf8 $Job.py $Options"
if ($Job -in 'render','capture','playback') { $binary='node'; $arguments="$Job.mjs $Options" }
$child=Start-Process -FilePath (Get-Command $binary).Source -ArgumentList $arguments -WorkingDirectory $PSScriptRoot -WindowStyle Hidden -RedirectStandardOutput "$log.log" -RedirectStandardError "$log.err" -PassThru
$handle=$child.Handle
Write-Output "pid=$($child.Id) limit=$Limit log=$log.log"
$clock=[Diagnostics.Stopwatch]::StartNew()
while (-not $child.HasExited) {
    if ($clock.Elapsed.TotalSeconds -ge $Limit) {
        taskkill.exe /PID $child.Id /T /F | Out-Null
        throw "timeout $Limit"
    }
    Start-Sleep -Milliseconds 750
    $child.Refresh()
}
$child.WaitForExit()
Write-Output "exit=$($child.ExitCode) seconds=$([math]::Round($clock.Elapsed.TotalSeconds,1))"
Get-Content "$log.log" -Encoding UTF8 -Tail 60
Get-Content "$log.err" -Encoding UTF8 -Tail 12
exit $child.ExitCode
