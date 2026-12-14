# 新的 D（藍鵲 D，V2 設計稿 logo-c1）→ Android App 圖示與 QR 中間的標誌（Windows PowerShell 5.1／7，System.Drawing）
# 來源：app/src/main/res/drawable-nodpi/v2_c1.png（1024，米白底）
# 產生：drawable-nodpi/ic_launcher_d_fg.png（432，米白底＋D；D 每一點都在自適應圖示的圓形安全區內）
#       drawable-nodpi/ic_launcher_d_mono.png（432，主題單色：D 的深色部分＝白、其他透明）
#       drawable-nodpi/ic_qr_d.png（144，QR 中間：米白圓角方塊＋D）
#       drawable-nodpi/ic_badge_d.png（192，App 內品牌徽章：米白圓＋D）
#       drawable-nodpi/ic_stat_d.png（96，通知小圖示：D 的整個剪影＝白，其他透明）
#       wear 也產生同一組 ic_launcher_d_fg／ic_launcher_d_mono／ic_stat_d
param([string]$Repo = (Resolve-Path "$PSScriptRoot\..\.."))
Add-Type -AssemblyName System.Drawing
Add-Type -ReferencedAssemblies System.Drawing -TypeDefinition @"
using System; using System.Drawing; using System.Drawing.Imaging; using System.Runtime.InteropServices;
public static class DPix {
  static int[] Read(Bitmap b){ var d=b.LockBits(new Rectangle(0,0,b.Width,b.Height),ImageLockMode.ReadOnly,PixelFormat.Format32bppArgb); var a=new int[b.Width*b.Height]; Marshal.Copy(d.Scan0,a,0,a.Length); b.UnlockBits(d); return a; }
  static void Write(Bitmap b,int[] a){ var d=b.LockBits(new Rectangle(0,0,b.Width,b.Height),ImageLockMode.WriteOnly,PixelFormat.Format32bppArgb); Marshal.Copy(a,0,d.Scan0,a.Length); b.UnlockBits(d); }
  static double Dist(int p,Color bg){ int r=(p>>16)&255,g=(p>>8)&255,bl=p&255; return Math.Sqrt((r-bg.R)*(r-bg.R)+(g-bg.G)*(g-bg.G)+(bl-bg.B)*(bl-bg.B)); }
  // 跟底色接近的變透明（10 以下全透明、24 以上全不透明，中間漸變），回傳去背後的圖
  public static Bitmap Cut(Bitmap src,Color bg){ var a=Read(src); for(int i=0;i<a.Length;i++){ double t=(Dist(a[i],bg)-10)/14.0; int al=(int)(Math.Max(0,Math.Min(1,t))*255); a[i]=(al<<24)|(a[i]&0xFFFFFF);} var o=new Bitmap(src.Width,src.Height,PixelFormat.Format32bppArgb); Write(o,a); return o; }
  // 不透明像素的外框
  public static Rectangle Box(Bitmap b){ var a=Read(b); int x0=b.Width,y0=b.Height,x1=0,y1=0; for(int y=0;y<b.Height;y++)for(int x=0;x<b.Width;x++) if(((a[y*b.Width+x]>>24)&255)>128){ if(x<x0)x0=x; if(x>x1)x1=x; if(y<y0)y0=y; if(y>y1)y1=y; } return Rectangle.FromLTRB(x0,y0,x1+1,y1+1); }
  // 不透明像素離外框中心最遠的距離（決定縮放，讓整個 D 落在圓裡）
  public static double Reach(Bitmap b,Rectangle r){ var a=Read(b); double cx=r.X+r.Width/2.0,cy=r.Y+r.Height/2.0,m=0; for(int y=r.Top;y<r.Bottom;y++)for(int x=r.Left;x<r.Right;x++) if(((a[y*b.Width+x]>>24)&255)>128){ double d=Math.Sqrt((x-cx)*(x-cx)+(y-cy)*(y-cy)); if(d>m)m=d; } return m; }
  // 單色：深色＝白（不透明度跟深淺），淺色（含白尾羽）＝透明
  // 剪影：不透明的地方全白（通知小圖示要整塊形狀，白尾羽也算）
  public static void Silhouette(Bitmap b){ var a=Read(b); for(int i=0;i<a.Length;i++){ int al=(a[i]>>24)&255; a[i]=(al<<24)|0xFFFFFF; } Write(b,a); }
  public static void Mono(Bitmap b){ var a=Read(b); for(int i=0;i<a.Length;i++){ int al=(a[i]>>24)&255; if(al==0) continue; int r=(a[i]>>16)&255,g=(a[i]>>8)&255,bl=a[i]&255; double l=(Math.Max(r,Math.Max(g,bl))+Math.Min(r,Math.Min(g,bl)))/510.0; int k=(int)(Math.Max(0,Math.Min(1,(0.75-l)/0.3))*al); a[i]=(k<<24)|0xFFFFFF; } Write(b,a); }
}
"@
$src = [System.Drawing.Bitmap]::new("$Repo\app\src\main\res\drawable-nodpi\v2_c1.png")
$out = "$Repo\app\src\main\res\drawable-nodpi"
$bg = $src.GetPixel(520, 520)                       # D 中間的米白
$cut = [DPix]::Cut($src, $bg)
$box = [DPix]::Box($cut)
$reach = [DPix]::Reach($cut, $box)

function New-Canvas([int]$n) {
  $b = [System.Drawing.Bitmap]::new($n, $n, [System.Drawing.Imaging.PixelFormat]::Format32bppArgb)
  $g = [System.Drawing.Graphics]::FromImage($b)
  $g.InterpolationMode = 'HighQualityBicubic'; $g.SmoothingMode = 'HighQuality'; $g.PixelOffsetMode = 'HighQuality'
  return @($b, $g)
}
function Draw-D($g, [int]$n, [double]$radius) {
  # D 最遠的一點落在畫布中心 radius 以內
  $s = $radius / $reach
  $w = $box.Width * $s; $h = $box.Height * $s
  $g.DrawImage($cut, [System.Drawing.RectangleF]::new(($n - $w) / 2, ($n - $h) / 2, $w, $h), [System.Drawing.RectangleF]$box, 'Pixel')
}

# 自適應圖示：108dp 畫布（432px），圓形安全區直徑 66dp → 半徑 132px，D 最遠的點剛好在 132 上
$fg, $g = New-Canvas 432
$g.Clear($bg); Draw-D $g 432 132; $g.Dispose()
$fg.Save("$out\ic_launcher_d_fg.png", 'Png')

$mono, $g = New-Canvas 432
$g.Clear([System.Drawing.Color]::Transparent); Draw-D $g 432 132; $g.Dispose()
[DPix]::Mono($mono)
$mono.Save("$out\ic_launcher_d_mono.png", 'Png')

# QR 中間：米白圓角方塊＋D（方塊放滿，D 稍微留邊）
$qr, $g = New-Canvas 144
$g.Clear([System.Drawing.Color]::Transparent)
$path = [System.Drawing.Drawing2D.GraphicsPath]::new(); $r = 34
$path.AddArc(0, 0, $r, $r, 180, 90); $path.AddArc(143 - $r, 0, $r, $r, 270, 90); $path.AddArc(143 - $r, 143 - $r, $r, $r, 0, 90); $path.AddArc(0, 143 - $r, $r, $r, 90, 90); $path.CloseFigure()
$g.FillPath([System.Drawing.SolidBrush]::new($bg), $path)
Draw-D $g 144 64; $g.Dispose()
$qr.Save("$out\ic_qr_d.png", 'Png')

# App 內徽章：米白圓＋D
$badge, $g = New-Canvas 192
$g.Clear([System.Drawing.Color]::Transparent)
$g.FillEllipse([System.Drawing.SolidBrush]::new($bg), 0, 0, 191, 191)
Draw-D $g 192 80; $g.Dispose()
$badge.Save("$out\ic_badge_d.png", 'Png')

# 通知小圖示：剪影
$stat, $g = New-Canvas 96
$g.Clear([System.Drawing.Color]::Transparent); Draw-D $g 96 46; $g.Dispose()
[DPix]::Silhouette($stat)
$stat.Save("$out\ic_stat_d.png", 'Png')

# 手錶：同一組圖
$wear = "$Repo\wear\src\main\res\drawable-nodpi"
New-Item -ItemType Directory -Force $wear | Out-Null
Copy-Item "$out\ic_launcher_d_fg.png", "$out\ic_launcher_d_mono.png", "$out\ic_stat_d.png" $wear

"bg=#" + $bg.R.ToString("X2") + $bg.G.ToString("X2") + $bg.B.ToString("X2") + " box=$box reach=$([int]$reach)"
