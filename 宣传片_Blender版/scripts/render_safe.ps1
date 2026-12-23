<#
安全渲染脚本：逐镜头调用 Blender，带硬超时与断点续渲。
已存在的帧会跳过，中断后重新执行即可接着渲。
#>
param(
    [string]$Quality = "final",
    [string]$Engine = "EEVEE",
    [int]$Samples = 64,
    [int]$TimeoutMinutes = 20,
    [string[]]$Shots = @("01", "02", "03", "04", "05")
)

$ErrorActionPreference = "Stop"
$root = Split-Path -Parent (Split-Path -Parent $MyInvocation.MyCommand.Path)
$blender = "D:\programSoftware\Blender\blender-5.3.1-windows-x64\blender.exe"
$scene = Join-Path $root "scripts\scene.py"
$logDir = Join-Path $root "build\logs"
New-Item -ItemType Directory -Path $logDir -Force | Out-Null

if (-not (Test-Path -LiteralPath $blender)) {
    Write-Error "找不到 Blender：$blender"
    exit 1
}

$totalSw = [Diagnostics.Stopwatch]::StartNew()
$results = @()

foreach ($shot in $Shots) {
    $frameDir = Join-Path $root "build\frames\$shot"
    New-Item -ItemType Directory -Path $frameDir -Force | Out-Null
    $existing = @(Get-ChildItem -LiteralPath $frameDir -Filter "frame_*.png" -ErrorAction SilentlyContinue)
    if ($existing.Count -ge 150 -and $Quality -eq "final") {
        Write-Host "[跳过] 镜头 $shot 已有 $($existing.Count) 帧"
        $results += [pscustomobject]@{ Shot = $shot; Frames = $existing.Count; Seconds = 0; Skipped = $true }
        continue
    }
    $log = Join-Path $logDir "render_$shot`_$Quality.log"
    Write-Host "[开始] 镜头 $shot ($Quality / $Engine / $Samples spp) -> $log"
    $sw = [Diagnostics.Stopwatch]::StartNew()
    $argList = @(
        "--background", "--python", $scene, "--",
        "--mode", "anim", "--shot", $shot,
        "--quality", $Quality, "--engine", $Engine, "--samples", "$Samples"
    )
    $proc = Start-Process -FilePath $blender -ArgumentList $argList -RedirectStandardOutput $log -RedirectStandardError "$log.err" -PassThru -WindowStyle Hidden
    $timeoutMs = $TimeoutMinutes * 60 * 1000
    if (-not $proc.WaitForExit($timeoutMs)) {
        Write-Warning "[超时] 镜头 $shot 超过 $TimeoutMinutes 分钟，强制结束进程树"
        taskkill /PID $proc.Id /T /F | Out-Null
        $results += [pscustomobject]@{ Shot = $shot; Frames = -1; Seconds = $sw.Elapsed.TotalSeconds; Skipped = $false; Timeout = $true }
        continue
    }
    $sw.Stop()
    $frames = @(Get-ChildItem -LiteralPath $frameDir -Filter "frame_*.png" -ErrorAction SilentlyContinue).Count
    $status = if ($proc.ExitCode -eq 0) { "成功" } else { "失败(退出码 $($proc.ExitCode))" }
    Write-Host "[完成] 镜头 $shot $status，$frames 帧，耗时 $([math]::Round($sw.Elapsed.TotalSeconds,1)) 秒"
    $results += [pscustomobject]@{ Shot = $shot; Frames = $frames; Seconds = $sw.Elapsed.TotalSeconds; Skipped = $false; Timeout = $false }
}

$totalSw.Stop()
Write-Host ""
Write-Host "===== 渲染汇总 ====="
$results | Format-Table -AutoSize
Write-Host "总耗时 $([math]::Round($totalSw.Elapsed.TotalMinutes,1)) 分钟"
