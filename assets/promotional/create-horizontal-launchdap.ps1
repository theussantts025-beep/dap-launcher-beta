$ErrorActionPreference = 'Stop'
Add-Type -AssemblyName System.Drawing

$project = (Resolve-Path (Join-Path $PSScriptRoot '..\..')).Path
$screens = Join-Path $project 'assets\screenshots'
$iconPath = Join-Path $project 'assets\identidade\dap-launcher-icon-original.jpg'
$W = 1920; $H = 1080

function New-RoundPath([float]$x,[float]$y,[float]$w,[float]$h,[float]$r) {
    $p=[System.Drawing.Drawing2D.GraphicsPath]::new(); $d=$r*2
    $p.AddArc($x,$y,$d,$d,180,90); $p.AddArc($x+$w-$d,$y,$d,$d,270,90)
    $p.AddArc($x+$w-$d,$y+$h-$d,$d,$d,0,90); $p.AddArc($x,$y+$h-$d,$d,$d,90,90)
    $p.CloseFigure(); return $p
}
function Draw-RoundPanel($g,[float]$x,[float]$y,[float]$w,[float]$h,[float]$r,[System.Drawing.Color]$fill,[System.Drawing.Color]$stroke) {
    $p=New-RoundPath $x $y $w $h $r; $b=[System.Drawing.SolidBrush]::new($fill); $pen=[System.Drawing.Pen]::new($stroke,2)
    $g.FillPath($b,$p); $g.DrawPath($pen,$p); $p.Dispose(); $b.Dispose(); $pen.Dispose()
}
function Draw-Text($g,[string]$text,[float]$x,[float]$y,[float]$size,[System.Drawing.Color]$color,[string]$weight='Regular') {
    $style=if($weight -eq 'Bold'){[System.Drawing.FontStyle]::Bold}else{[System.Drawing.FontStyle]::Regular}
    $f=[System.Drawing.Font]::new('Segoe UI',$size,$style,[System.Drawing.GraphicsUnit]::Pixel); $b=[System.Drawing.SolidBrush]::new($color)
    $g.DrawString($text,$f,$b,[System.Drawing.PointF]::new($x,$y)); $f.Dispose(); $b.Dispose()
}
function Draw-RoundImage($g,[string]$path,[float]$x,[float]$y,[float]$w,[float]$h,[float]$r) {
    $im=[System.Drawing.Image]::FromFile($path); $p=New-RoundPath $x $y $w $h $r; $g.SetClip($p)
    $g.DrawImage($im,[System.Drawing.Rectangle]::new([int]$x,[int]$y,[int]$w,[int]$h)); $g.ResetClip()
    $pen=[System.Drawing.Pen]::new([System.Drawing.Color]::FromArgb(180,255,255,255),3); $g.DrawPath($pen,$p)
    $pen.Dispose(); $p.Dispose(); $im.Dispose()
}
function New-Canvas([string]$path,[System.Drawing.Color]$a,[System.Drawing.Color]$b) {
    $bmp=[System.Drawing.Bitmap]::new($W,$H); $g=[System.Drawing.Graphics]::FromImage($bmp)
    $g.SmoothingMode=[System.Drawing.Drawing2D.SmoothingMode]::AntiAlias
    $g.InterpolationMode=[System.Drawing.Drawing2D.InterpolationMode]::HighQualityBicubic
    $g.PixelOffsetMode=[System.Drawing.Drawing2D.PixelOffsetMode]::HighQuality
    $g.TextRenderingHint=[System.Drawing.Text.TextRenderingHint]::AntiAliasGridFit
    $bg=[System.Drawing.Drawing2D.LinearGradientBrush]::new([System.Drawing.Rectangle]::new(0,0,$W,$H),$a,$b,26.0)
    $g.FillRectangle($bg,0,0,$W,$H); $bg.Dispose()
    return @{Bitmap=$bmp;Graphics=$g;Path=$path}
}
function Save-Canvas($c) { $c.Bitmap.Save($c.Path,[System.Drawing.Imaging.ImageFormat]::Png); $c.Graphics.Dispose(); $c.Bitmap.Dispose() }
function Draw-Brand($g,[float]$x,[float]$y,[float]$iconSize,[string]$subline) {
    $im=[System.Drawing.Image]::FromFile($iconPath); $circle=[System.Drawing.Drawing2D.GraphicsPath]::new(); $circle.AddEllipse($x,$y,$iconSize,$iconSize)
    $g.SetClip($circle); $g.DrawImage($im,[System.Drawing.Rectangle]::new([int]$x,[int]$y,[int]$iconSize,[int]$iconSize)); $g.ResetClip()
    $im.Dispose(); $circle.Dispose(); Draw-RoundPanel $g ($x-5) ($y-5) ($iconSize+10) ($iconSize+10) (($iconSize+10)/2) ([System.Drawing.Color]::FromArgb(0,255,255,255)) ([System.Drawing.Color]::FromArgb(160,255,255,255))
    Draw-Text $g 'LaunchDAP' ($x+$iconSize+28) ($y+2) 48 ([System.Drawing.Color]::FromArgb(255,25,27,43)) 'Bold'
    Draw-Text $g $subline ($x+$iconSize+30) ($y+58) 21 ([System.Drawing.Color]::FromArgb(255,68,73,98)) 'Regular'
}
function Draw-Confetti($g) {
    $colors=@([System.Drawing.Color]::FromArgb(120,255,104,153),[System.Drawing.Color]::FromArgb(120,73,189,236),[System.Drawing.Color]::FromArgb(145,255,211,82),[System.Drawing.Color]::FromArgb(120,115,214,155))
    $items=@(@(1100,90,20),@(1150,175,12),@(1840,210,18),@(1130,940,15),@(30,900,18),@(1870,780,22),@(1040,70,10),@(1780,120,12),@(1720,970,15),@(950,980,12))
    for($i=0;$i -lt $items.Count;$i++){ $v=$items[$i]; $brush=[System.Drawing.SolidBrush]::new($colors[$i%$colors.Count]); $g.FillEllipse($brush,$v[0],$v[1],$v[2],$v[2]); $brush.Dispose() }
}
function Draw-Chip($g,[float]$x,[float]$y,[float]$w,[string]$text,[System.Drawing.Color]$fill,[System.Drawing.Color]$ink) {
    Draw-RoundPanel $g $x $y $w 62 28 $fill ([System.Drawing.Color]::FromArgb(160,255,255,255))
    Draw-Text $g $text ($x+22) ($y+15) 22 $ink 'Bold'
}

# 16:9 cover art with a bright, playful palette and the real player screen.
$hero=New-Canvas (Join-Path $PSScriptRoot 'launchdap-capa-horizontal.png') ([System.Drawing.Color]::FromArgb(255,212,241,255)) ([System.Drawing.Color]::FromArgb(255,255,221,236))
$g=$hero.Graphics
$blob=[System.Drawing.SolidBrush]::new([System.Drawing.Color]::FromArgb(145,157,220,255)); $g.FillEllipse($blob,940,-150,470,470); $blob.Dispose()
$blob=[System.Drawing.SolidBrush]::new([System.Drawing.Color]::FromArgb(150,255,185,205)); $g.FillEllipse($blob,1450,650,560,560); $blob.Dispose()
Draw-Confetti $g
Draw-Brand $g 72 56 94 'BETA 0.0.2  ·  ANDROID 9+'
Draw-RoundPanel $g 70 242 1040 610 54 ([System.Drawing.Color]::FromArgb(90,255,255,255)) ([System.Drawing.Color]::FromArgb(115,255,255,255))
Draw-Text $g 'Sua música.' 112 292 76 ([System.Drawing.Color]::FromArgb(255,25,27,43)) 'Bold'
Draw-Text $g 'Seu estilo.' 112 382 76 ([System.Drawing.Color]::FromArgb(255,225,65,121)) 'Bold'
Draw-Text $g 'Uma tela inicial Android feita para virar DAP.' 116 493 32 ([System.Drawing.Color]::FromArgb(255,49,54,78)) 'Regular'
Draw-Text $g 'Capas, controles e cores em destaque.' 116 544 30 ([System.Drawing.Color]::FromArgb(255,49,54,78)) 'Regular'
Draw-Chip $g 116 649 205 '5 temas' ([System.Drawing.Color]::FromArgb(255,255,255,255)) ([System.Drawing.Color]::FromArgb(255,45,48,70))
Draw-Chip $g 340 649 255 'MP3 offline' ([System.Drawing.Color]::FromArgb(255,255,255,255)) ([System.Drawing.Color]::FromArgb(255,45,48,70))
Draw-Chip $g 614 649 382 'Players compatíveis' ([System.Drawing.Color]::FromArgb(255,255,255,255)) ([System.Drawing.Color]::FromArgb(255,45,48,70))
Draw-RoundPanel $g 1245 14 557 1052 48 ([System.Drawing.Color]::FromArgb(255,31,30,43)) ([System.Drawing.Color]::FromArgb(150,255,255,255))
Draw-RoundImage $g (Join-Path $screens 'play-imersivo.png') 1258 26 531 1028 38
Draw-RoundPanel $g 1457 91 285 60 28 ([System.Drawing.Color]::FromArgb(235,255,255,255)) ([System.Drawing.Color]::FromArgb(155,255,255,255))
Draw-Text $g 'PLAY IMERSIVO' 1480 107 22 ([System.Drawing.Color]::FromArgb(255,50,44,67)) 'Bold'
Save-Canvas $hero

# Feature overview with an album-colored screenshot and playful rounded labels.
$features=New-Canvas (Join-Path $PSScriptRoot 'launchdap-recursos-horizontal.png') ([System.Drawing.Color]::FromArgb(255,220,250,237)) ([System.Drawing.Color]::FromArgb(255,255,239,202))
$g=$features.Graphics; Draw-Confetti $g
$blob=[System.Drawing.SolidBrush]::new([System.Drawing.Color]::FromArgb(100,255,151,188)); $g.FillEllipse($blob,1540,-170,500,500); $blob.Dispose()
Draw-RoundPanel $g 62 92 466 894 48 ([System.Drawing.Color]::FromArgb(255,32,31,43)) ([System.Drawing.Color]::FromArgb(150,255,255,255))
Draw-RoundImage $g (Join-Path $screens 'play-especial.png') 76 106 438 866 34
Draw-Brand $g 595 62 78 'BETA 0.0.2  ·  ANDROID 9+'
Draw-Text $g 'Tudo para ouvir' 600 195 61 ([System.Drawing.Color]::FromArgb(255,25,27,43)) 'Bold'
Draw-Text $g 'do seu jeito.' 600 262 61 ([System.Drawing.Color]::FromArgb(255,225,65,121)) 'Bold'
$cards=@(
    @{X=596;Y=370;Fill=[System.Drawing.Color]::FromArgb(238,255,255,255);Accent=[System.Drawing.Color]::FromArgb(255,78,167,222);N='01';T='Cinco temas';D="Padrão, especial, imersivo, AMOLED e disco."},
    @{X=1248;Y=370;Fill=[System.Drawing.Color]::FromArgb(238,255,255,255);Accent=[System.Drawing.Color]::FromArgb(255,229,89,132);N='02';T='Biblioteca MP3';D="Arquivos locais para ouvir offline."},
    @{X=596;Y=650;Fill=[System.Drawing.Color]::FromArgb(238,255,255,255);Accent=[System.Drawing.Color]::FromArgb(255,87,180,137);N='03';T='Players compatíveis';D="Faixa atual e controles disponíveis na home."},
    @{X=1248;Y=650;Fill=[System.Drawing.Color]::FromArgb(238,255,255,255);Accent=[System.Drawing.Color]::FromArgb(255,161,111,210);N='04';T='Letras';D="Quando disponíveis, com suporte a arquivos LRC."}
)
foreach($c in $cards) {
    Draw-RoundPanel $g $c.X $c.Y 590 232 34 $c.Fill ([System.Drawing.Color]::FromArgb(180,$c.Accent.R,$c.Accent.G,$c.Accent.B))
    $num=[System.Drawing.SolidBrush]::new($c.Accent); $g.FillEllipse($num,($c.X+25),($c.Y+25),58,58); $num.Dispose()
    Draw-Text $g $c.N ($c.X+36) ($c.Y+40) 18 ([System.Drawing.Color]::White) 'Bold'
    Draw-Text $g $c.T ($c.X+104) ($c.Y+25) 30 ([System.Drawing.Color]::FromArgb(255,30,31,48)) 'Bold'
    Draw-Text $g $c.D ($c.X+104) ($c.Y+82) 23 ([System.Drawing.Color]::FromArgb(255,67,70,91)) 'Regular'
}
Draw-Text $g 'Letras, tradução e controles externos dependem do serviço e da conexão.' 600 930 21 ([System.Drawing.Color]::FromArgb(255,68,73,98)) 'Regular'
Save-Canvas $features

# Five-theme strip with colorful cards and five different tracks.
$themes=New-Canvas (Join-Path $PSScriptRoot 'launchdap-temas-horizontal.png') ([System.Drawing.Color]::FromArgb(255,231,243,255)) ([System.Drawing.Color]::FromArgb(255,255,232,242))
$g=$themes.Graphics; Draw-Confetti $g
Draw-Brand $g 62 38 76 'CINCO TEMAS  ·  CINCO FAIXAS'
Draw-Text $g 'Encontre o seu jeito de ouvir.' 62 140 52 ([System.Drawing.Color]::FromArgb(255,25,27,43)) 'Bold'
$themeCards=@(
    @{File='tema-padrao.png';Name='Tema padrão';Song='Looking For Me · Gareth Donkin';Color=[System.Drawing.Color]::FromArgb(255,190,111,106)},
    @{File='play-especial.png';Name='Play especial';Song='Had Enough · Duckwrth';Color=[System.Drawing.Color]::FromArgb(255,112,157,124)},
    @{File='play-imersivo.png';Name='Play imersivo';Song='She Did It Again · Tyla';Color=[System.Drawing.Color]::FromArgb(255,227,78,139)},
    @{File='tema-amoled.png';Name='Tema AMOLED';Song='Waiting Room · Jenevieve';Color=[System.Drawing.Color]::FromArgb(255,52,58,73)},
    @{File='play-disco.png';Name='Play disco';Song='5432ON · Lolo Zouaï';Color=[System.Drawing.Color]::FromArgb(255,75,78,91)}
)
$x=62
foreach($c in $themeCards) {
    Draw-RoundPanel $g $x 250 340 754 34 ([System.Drawing.Color]::FromArgb(235,255,255,255)) ([System.Drawing.Color]::FromArgb(175,$c.Color.R,$c.Color.G,$c.Color.B))
    Draw-RoundPanel $g ($x+28) 270 284 600 27 ([System.Drawing.Color]::FromArgb(255,28,29,42)) ([System.Drawing.Color]::FromArgb(150,255,255,255))
    Draw-RoundImage $g (Join-Path $screens $c.File) ($x+35) 277 270 586 20
    $b=[System.Drawing.SolidBrush]::new($c.Color); $g.FillEllipse($b,($x+30),892,20,20); $b.Dispose()
    Draw-Text $g $c.Name ($x+61) 881 24 ([System.Drawing.Color]::FromArgb(255,27,29,45)) 'Bold'
    Draw-Text $g $c.Song ($x+30) 925 16 ([System.Drawing.Color]::FromArgb(255,72,76,96)) 'Regular'
    $x += 360
}
Draw-Text $g 'LaunchDAP Beta 0.0.2  ·  Android 9 ou superior' 62 1024 21 ([System.Drawing.Color]::FromArgb(255,69,74,97)) 'Regular'
Save-Canvas $themes

Get-ChildItem -LiteralPath $PSScriptRoot -Filter 'launchdap-*-horizontal.png' | Select-Object Name,Length
Get-Item -LiteralPath (Join-Path $PSScriptRoot 'launchdap-temas-horizontal.png') | Select-Object Name,Length
