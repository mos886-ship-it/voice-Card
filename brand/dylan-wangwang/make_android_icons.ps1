# 王王圖示 → Android 資源（PowerShell 7，Windows 內建 System.Drawing）
# 產生：drawable-nodpi/ic_launcher_wang_fg.png（432，米白底＋狗頭，在安全區內）
#       drawable-nodpi/ic_launcher_wang_mono.png（432，主題單色：狗頭深色部分＝白、其他透明）
#       drawable-nodpi/ic_stat_wang.png（96，通知小圖示：同上，狗頭放滿）
param([string]$Repo = (Resolve-Path "$PSScriptRoot\..\.."))
Add-Type -AssemblyName System.Drawing
$src = [System.Drawing.Bitmap]::new("$Repo\brand\dylan-wangwang\wangwang-icon.png")
$out = "$Repo\app\src\main\res\drawable-nodpi"
$bg = $src.GetPixel(8, 8)

function New-Canvas([int]$n) {
  $b = [System.Drawing.Bitmap]::new($n, $n, [System.Drawing.Imaging.PixelFormat]::Format32bppArgb)
  $g = [System.Drawing.Graphics]::FromImage($b)
  $g.InterpolationMode = [System.Drawing.Drawing2D.InterpolationMode]::HighQualityBicubic
  $g.SmoothingMode = [System.Drawing.Drawing2D.SmoothingMode]::HighQuality
  $g.PixelOffsetMode = [System.Drawing.Drawing2D.PixelOffsetMode]::HighQuality
  return @($b, $g)
}

# 狗頭（深色）範圍
$minX = $src.Width; $minY = $src.Height; $maxX = 0; $maxY = 0
for ($y = 0; $y -lt $src.Height; $y += 2) { for ($x = 0; $x -lt $src.Width; $x += 2) {
  if ($src.GetPixel($x, $y).GetBrightness() -lt 0.4) {
    if ($x -lt $minX) { $minX = $x }; if ($x -gt $maxX) { $maxX = $x }
    if ($y -lt $minY) { $minY = $y }; if ($y -gt $maxY) { $maxY = $y } } } }
$crop = [System.Drawing.Rectangle]::new($minX, $minY, $maxX - $minX + 1, $maxY - $minY + 1)

function Draw-Dog($g, [int]$n, [double]$frac) {
  # 狗頭最長邊佔畫布 frac，置中
  $s = $n * $frac / [Math]::Max($crop.Width, $crop.Height)
  $w = $crop.Width * $s; $h = $crop.Height * $s
  $dst = [System.Drawing.RectangleF]::new(($n - $w) / 2, ($n - $h) / 2, $w, $h)
  $g.DrawImage($src, $dst, [System.Drawing.RectangleF]$crop, [System.Drawing.GraphicsUnit]::Pixel)
}

function To-Mask($b) {
  # 深色＝白（不透明度跟著深淺，邊緣平滑），淺色＝透明
  for ($y = 0; $y -lt $b.Height; $y++) { for ($x = 0; $x -lt $b.Width; $x++) {
    $p = $b.GetPixel($x, $y)
    if ($p.A -eq 0) { continue }
    $l = $p.GetBrightness()
    $a = [int][Math]::Max(0, [Math]::Min(255, (0.62 - $l) / 0.4 * 255))
    $b.SetPixel($x, $y, [System.Drawing.Color]::FromArgb($a, 255, 255, 255)) } }
}

# 前景：米白鋪滿＋狗頭佔 60%（自適應圖示安全區 66/108）
$fg, $g = New-Canvas 432
$g.Clear($bg); Draw-Dog $g 432 0.60; $g.Dispose()
$fg.Save("$out\ic_launcher_wang_fg.png", [System.Drawing.Imaging.ImageFormat]::Png)

# 主題單色
$mono, $g = New-Canvas 432
$g.Clear([System.Drawing.Color]::Transparent); Draw-Dog $g 432 0.60; $g.Dispose()
To-Mask $mono
$mono.Save("$out\ic_launcher_wang_mono.png", [System.Drawing.Imaging.ImageFormat]::Png)

# 通知小圖示
$stat, $g = New-Canvas 96
$g.Clear([System.Drawing.Color]::Transparent); Draw-Dog $g 96 0.92; $g.Dispose()
To-Mask $stat
$stat.Save("$out\ic_stat_wang.png", [System.Drawing.Imaging.ImageFormat]::Png)

"bg=#" + $bg.R.ToString("X2") + $bg.G.ToString("X2") + $bg.B.ToString("X2")
