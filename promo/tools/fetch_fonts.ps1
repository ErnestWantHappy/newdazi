# 下载开源中文字体（思源宋体 / 思源黑体，SIL OFL 许可），失败时由渲染脚本回退到系统等线。
$ErrorActionPreference = 'Continue'
$root = Split-Path -Parent (Split-Path -Parent $PSScriptRoot)
$dest = Join-Path $root 'promo\assets\fonts'
New-Item -ItemType Directory -Force -Path $dest | Out-Null

$base = 'https://github.com/notofonts/noto-cjk/raw/main'
$list = @(
  @{ u = "$base/Serif/SubsetOTF/SC/NotoSerifSC-ExtraLight.otf"; f = 'NotoSerifSC-ExtraLight.otf' },
  @{ u = "$base/Serif/SubsetOTF/SC/NotoSerifSC-Light.otf"; f = 'NotoSerifSC-Light.otf' },
  @{ u = "$base/Sans/SubsetOTF/SC/NotoSansSC-Light.otf"; f = 'NotoSansSC-Light.otf' },
  @{ u = "$base/Sans/SubsetOTF/SC/NotoSansSC-Regular.otf"; f = 'NotoSansSC-Regular.otf' }
)

foreach ($item in $list) {
  $out = Join-Path $dest $item.f
  if (Test-Path $out) { Write-Output "skip $($item.f)"; continue }
  Write-Output "get $($item.f)"
  & curl.exe -L --fail --silent --show-error --max-time 900 -o $out $item.u
  Write-Output "exit=$LASTEXITCODE size=$((Get-Item $out -ErrorAction SilentlyContinue).Length)"
}
Write-Output 'DONE'
