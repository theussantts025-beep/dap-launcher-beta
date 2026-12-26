$ErrorActionPreference = 'Stop'
Add-Type -AssemblyName System.Drawing

$project = (Resolve-Path (Join-Path $PSScriptRoot '..\..')).Path
$screens = Join-Path $project 'assets\screenshots'
$iconPath = Join-Path $project 'assets\identidade\dap-launcher-icon-original.jpg'
$outPath = Join-Path $PSScriptRoot 'launchdap-github-showcase.png'
$W=1920; $H=1080

function New-RoundPath([float]$x,[float]$y,[float]$w,[float]$h,[float]$r) {
    $p=[System.Drawing.Drawing2D.GraphicsPath]::new(); $d=$r*2
    $p.AddArc($x,$y,$d,$d,180,90); $p.AddArc($x+$w-$d,$y,$d,$d,270,90)
    $p.AddArc($x+$w-$d,$y+$h-$d,$d,$d,0,90); $p.AddArc($x,$y+$h-$d,$d,$d,90,90); $p.CloseFigure(); return $p
}
function Fill-Round($g,[float]$x,[float]$y,[float]$w,[float]$h,[float]$r,[System.Drawing.Color]$fill,[System.Drawing.Color]$stroke) {
    $p=New-RoundPath $x $y $w $h $r; $b=[System.Drawing.SolidBrush]::new($fill); $pen=[System.Drawing.Pen]::new($stroke,2)
    $g.FillPath($b,$p); $g.DrawPath($pen,$p); $p.Dispose(); $b.Dispose(); $pen.Dispose()
}
function Text($g,[string]$value,[float]$x,[float]$y,[float]$size,[System.Drawing.Color]$color,[string]$weight='Regular') {
    $style=if($weight -eq 'Bold'){[System.Drawing.FontStyle]::Bold}else{[System.Drawing.FontStyle]::Regular}
    $font=[System.Drawing.Font]::new('Segoe UI',$size,$style,[System.Drawing.GraphicsUnit]::Pixel); $brush=[System.Drawing.SolidBrush]::new($color)
    $g.DrawString($value,$font,$brush,[System.Drawing.PointF]::new($x,$y)); $font.Dispose(); $brush.Dispose()
}
function Text-Centered($g,[string]$value,[float]$centerX,[float]$y,[float]$size,[System.Drawing.Color]$color,[string]$weight='Regular') {
    $style=if($weight -eq 'Bold'){[System.Drawing.FontStyle]::Bold}else{[System.Drawing.FontStyle]::Regular}
    $font=[System.Drawing.Font]::new('Segoe UI',$size,$style,[System.Drawing.GraphicsUnit]::Pixel); $brush=[System.Drawing.SolidBrush]::new($color)
    $measure=$g.MeasureString($value,$font); $g.DrawString($value,$font,$brush,[System.Drawing.PointF]::new($centerX-$measure.Width/2,$y)); $font.Dispose(); $brush.Dispose()
}
function Round-Image($g,[string]$path,[float]$x,[float]$y,[float]$w,[float]$h,[float]$r) {
    $im=[System.Drawing.Image]::FromFile($path); $p=New-RoundPath $x $y $w $h $r; $g.SetClip($p)
    $g.DrawImage($im,[System.Drawing.Rectangle]::new([int]$x,[int]$y,[int]$w,[int]$h)); $g.ResetClip()
    $pen=[System.Drawing.Pen]::new([System.Drawing.Color]::FromArgb(210,255,255,255),3); $g.DrawPath($pen,$p)
    $pen.Dispose(); $p.Dispose(); $im.Dispose()
}
function Chip($g,[float]$x,[float]$y,[float]$w,[string]$label,[System.Drawing.Color]$fill,[System.Drawing.Color]$ink) {
    Fill-Round $g $x $y $w 58 25 $fill ([System.Drawing.Color]::FromArgb(150,255,255,255)); Text $g $label ($x+19) ($y+14) 22 $ink 'Bold'
}

$bmp=[System.Drawing.Bitmap]::new($W,$H); $g=[System.Drawing.Graphics]::FromImage($bmp)
$g.SmoothingMode=[System.Drawing.Drawing2D.SmoothingMode]::AntiAlias
$g.InterpolationMode=[System.Drawing.Drawing2D.InterpolationMode]::HighQualityBicubic
$g.PixelOffsetMode=[System.Drawing.Drawing2D.PixelOffsetMode]::HighQuality
$g.TextRenderingHint=[System.Drawing.Text.TextRenderingHint]::AntiAliasGridFit
$bg=[System.Drawing.Drawing2D.LinearGradientBrush]::new([System.Drawing.Rectangle]::new(0,0,$W,$H),[System.Drawing.Color]::FromArgb(255,116,50,234),[System.Drawing.Color]::FromArgb(255,255,92,190),28.0)
$g.FillRectangle($bg,0,0,$W,$H); $bg.Dispose()
$glow=[System.Drawing.SolidBrush]::new([System.Drawing.Color]::FromArgb(52,255,255,255)); $g.FillEllipse($glow,-180,615,480,480); $g.FillEllipse($glow,1550,-170,480,480); $glow.Dispose()

# Browser-style project window.
Fill-Round $g 92 45 1736 990 40 ([System.Drawing.Color]::FromArgb(255,13,17,27)) ([System.Drawing.Color]::FromArgb(170,255,255,255))
$bar=[System.Drawing.SolidBrush]::new([System.Drawing.Color]::FromArgb(255,23,27,39)); $g.FillRectangle($bar,94,47,1732,58); $bar.Dispose()
$dotColors=@([System.Drawing.Color]::FromArgb(255,255,95,103),[System.Drawing.Color]::FromArgb(255,255,194,74),[System.Drawing.Color]::FromArgb(255,79,209,133)); $dx=132
foreach($c in $dotColors){$b=[System.Drawing.SolidBrush]::new($c);$g.FillEllipse($b,$dx,68,18,18);$b.Dispose();$dx+=31}
$line=[System.Drawing.Pen]::new([System.Drawing.Color]::FromArgb(120,177,187,212),2); $g.DrawLine($line,120,164,1800,164); $line.Dispose()
Text $g 'README' 188 123 27 ([System.Drawing.Color]::White) 'Bold'
Text $g 'Recursos' 345 123 25 ([System.Drawing.Color]::FromArgb(225,209,214,230))
Text $g 'Temas' 500 123 25 ([System.Drawing.Color]::FromArgb(225,209,214,230))
Text $g 'Instalação' 635 123 25 ([System.Drawing.Color]::FromArgb(225,209,214,230))
$underline=[System.Drawing.Pen]::new([System.Drawing.Color]::FromArgb(255,255,115,142),5); $g.DrawLine($underline,180,159,292,159); $underline.Dispose()
# Menu glyph at top right.
$menuPen=[System.Drawing.Pen]::new([System.Drawing.Color]::FromArgb(240,235,239,250),4); foreach($yy in @(127,139,151)){$g.DrawLine($menuPen,1750,$yy,1782,$yy)}; $menuPen.Dispose()

# Brand and concise project description.
$icon=[System.Drawing.Image]::FromFile($iconPath); $iconPathShape=New-RoundPath 222 225 112 112 24; $g.SetClip($iconPathShape); $g.DrawImage($icon,[System.Drawing.Rectangle]::new(222,225,112,112)); $g.ResetClip(); $icon.Dispose()
$iconBorder=[System.Drawing.Pen]::new([System.Drawing.Color]::FromArgb(180,255,255,255),3); $g.DrawPath($iconBorder,$iconPathShape); $iconBorder.Dispose(); $iconPathShape.Dispose()
Text $g 'LaunchDAP' 216 365 72 ([System.Drawing.Color]::FromArgb(255,248,249,255)) 'Bold'
Text $g 'Seu Android antigo,' 220 462 32 ([System.Drawing.Color]::FromArgb(255,218,224,240)) 'Bold'
Text $g 'com música em primeiro plano.' 220 502 32 ([System.Drawing.Color]::FromArgb(255,218,224,240)) 'Bold'
Text $g 'Um launcher musical para ouvir do seu jeito:' 222 560 27 ([System.Drawing.Color]::FromArgb(255,185,195,218))
Text $g 'capa em destaque, biblioteca MP3 e controles' 222 600 27 ([System.Drawing.Color]::FromArgb(255,185,195,218))
Text $g 'dos players compatíveis com o Android.' 222 640 27 ([System.Drawing.Color]::FromArgb(255,185,195,218))
Chip $g 220 720 185 'BETA 0.0.2' ([System.Drawing.Color]::FromArgb(255,73,211,160)) ([System.Drawing.Color]::FromArgb(255,13,41,36))
Chip $g 420 720 190 'ANDROID 9+' ([System.Drawing.Color]::FromArgb(255,105,193,255)) ([System.Drawing.Color]::FromArgb(255,16,37,57))
Chip $g 625 720 185 'CINCO TEMAS' ([System.Drawing.Color]::FromArgb(255,255,208,104)) ([System.Drawing.Color]::FromArgb(255,54,39,13))

# Real player screens, layered like a compact device gallery.
$frames=@(
    @{File='play-especial.png';X=884;Y=326;W=255;H=538;Label='PLAY ESPECIAL'},
    @{File='play-imersivo.png';X=1114;Y=218;W=326;H=690;Label='PLAY IMERSIVO'},
    @{File='tema-amoled.png';X=1415;Y=326;W=255;H=538;Label='TEMA AMOLED'}
)
foreach($f in $frames){
    $shadow=[System.Drawing.SolidBrush]::new([System.Drawing.Color]::FromArgb(100,0,0,0)); $shadowPath=New-RoundPath ($f.X+12) ($f.Y+16) $f.W $f.H 32; $g.FillPath($shadow,$shadowPath); $shadow.Dispose(); $shadowPath.Dispose()
    Fill-Round $g $f.X $f.Y $f.W $f.H 32 ([System.Drawing.Color]::FromArgb(255,5,7,12)) ([System.Drawing.Color]::FromArgb(200,255,255,255))
    Round-Image $g (Join-Path $screens $f.File) ($f.X+8) ($f.Y+8) ($f.W-16) ($f.H-16) 26
}

# Small footer statement inside the showcase.
Text $g 'ANDROID 9 OU SUPERIOR' 220 927 19 ([System.Drawing.Color]::FromArgb(255,129,143,172)) 'Bold'
Text $g 'PLAYER · TEMAS · BIBLIOTECA LOCAL' 884 940 18 ([System.Drawing.Color]::FromArgb(255,157,168,192)) 'Bold'

$bmp.Save($outPath,[System.Drawing.Imaging.ImageFormat]::Png); $g.Dispose(); $bmp.Dispose()
Write-Output $outPath
