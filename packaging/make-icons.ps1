<#
  Draws Aerie's icon and writes it in the formats the packages need:
    packaging/aerie.ico    (Windows: 16, 24, 32, 48, 64, 128, 256 px, PNG-compressed entries)
    packaging/aerie.icns   (macOS: 16 to 1024 px, PNG entries)
    src/main/resources/icons/aerie.png  (window icon, 256 px)
  The design (same as packaging/aerie.svg): a dark rounded tile with a peak shaped like the letter A, an amber
  light above the summit, the lookout that keeps watch, and a bar top right. Turned a quarter to the right the
  peak and the bar read ">_", a terminal prompt.
  Run from the repository root:  powershell -ExecutionPolicy Bypass -File packaging\make-icons.ps1
#>
Add-Type -AssemblyName System.Drawing
$ErrorActionPreference = "Stop"
$root = Split-Path -Parent $PSScriptRoot
if (-not (Test-Path (Join-Path $root "settings.gradle.kts"))) { $root = (Get-Location).Path }

function RoundedRect([float]$x, [float]$y, [float]$w, [float]$h, [float]$r) {
    $p = New-Object System.Drawing.Drawing2D.GraphicsPath
    $d = 2 * $r
    $p.AddArc($x, $y, $d, $d, 180, 90)
    $p.AddArc($x + $w - $d, $y, $d, $d, 270, 90)
    $p.AddArc($x + $w - $d, $y + $h - $d, $d, $d, 0, 90)
    $p.AddArc($x, $y + $h - $d, $d, $d, 90, 90)
    $p.CloseFigure()
    return $p
}

function Color([string]$hex) { return [System.Drawing.ColorTranslator]::FromHtml($hex) }
function Pt([float]$x, [float]$y) { return New-Object System.Drawing.PointF $x, $y }

function RoundPen($brush, [float]$width) {
    $pen = New-Object System.Drawing.Pen $brush, $width
    $pen.StartCap = [System.Drawing.Drawing2D.LineCap]::Round
    $pen.EndCap = [System.Drawing.Drawing2D.LineCap]::Round
    $pen.LineJoin = [System.Drawing.Drawing2D.LineJoin]::Round
    return $pen
}

function Draw([int]$size) {
    $bmp = New-Object System.Drawing.Bitmap $size, $size, ([System.Drawing.Imaging.PixelFormat]::Format32bppArgb)
    $g = [System.Drawing.Graphics]::FromImage($bmp)
    $g.SmoothingMode = [System.Drawing.Drawing2D.SmoothingMode]::AntiAlias
    $g.PixelOffsetMode = [System.Drawing.Drawing2D.PixelOffsetMode]::HighQuality
    $g.Clear([System.Drawing.Color]::Transparent)
    $s = $size / 1024.0
    # Small icons get bolder strokes so the shape survives at 16-32 px.
    $bold = if ($size -le 32) { 1.25 } else { 1.0 }

    # Tile: deep night blue, lighter at the top.
    $tile = RoundedRect (40 * $s) (40 * $s) (944 * $s) (944 * $s) (210 * $s)
    $sky = New-Object System.Drawing.Drawing2D.LinearGradientBrush((Pt 0 (40 * $s)), (Pt 0 (984 * $s)), (Color "#26304A"), (Color "#0C0F18"))
    $g.FillPath($sky, $tile)

    # The mountains rise from the bottom edge of the tile and are cut off by it.
    $g.SetClip($tile)
    function Poly($brush, [float[]]$xy) {
        $pts = for ($i = 0; $i -lt $xy.Count; $i += 2) { Pt ($xy[$i] * $s) ($xy[$i + 1] * $s) }
        $g.FillPolygon($brush, [System.Drawing.PointF[]]$pts)
    }

    # A lower peak behind, to the right.
    Poly (New-Object System.Drawing.SolidBrush (Color "#2C426B")) @(770, 560, 1110, 1010, 430, 1010)

    # The main peak, shaped like an A without its crossbar: light at the summit, blue at the foot.
    $rock = New-Object System.Drawing.Drawing2D.LinearGradientBrush((Pt 0 (290 * $s)), (Pt 0 (1010 * $s)), (Color "#D6E8FF"), (Color "#3F7FEA"))
    $rock.WrapMode = [System.Drawing.Drawing2D.WrapMode]::TileFlipXY
    $leg = 136 * $bold
    $inner = @(512, (520 + ($leg - 136) * 1.6), (810 + 136 - $leg), 1010, (214 - 136 + $leg), 1010)
    Poly $rock (@(512, 300, 946, 1010) + $inner[2..3] + $inner[0..1] + $inner[4..5] + @(78, 1010))
    # Inside the A is sky, so the peak behind does not show through it.
    Poly $sky $inner
    $g.ResetClip()

    # The cursor: a bar top right in the peak's colours. Turned a quarter to the right, the peak is a ">" and this bar
    # its "_": a terminal prompt (with the light between them).
    $barW = 104 * $bold
    $bar = RoundedRect ((812 - $barW / 2) * $s) (190 * $s) ($barW * $s) (260 * $s) (14 * $s)
    $barBrush = New-Object System.Drawing.Drawing2D.LinearGradientBrush((Pt 0 (189 * $s)), (Pt 0 (560 * $s)), (Color "#D6E8FF"), (Color "#3F7FEA"))
    $g.FillPath($barBrush, $bar)

    # The lookout: an amber light above the summit, with a soft glow fading out.
    $r1 = 104 * $s
    $halo = New-Object System.Drawing.Drawing2D.GraphicsPath
    $halo.AddEllipse((512 * $s - $r1), (186 * $s - $r1), 2 * $r1, 2 * $r1)
    $glow = New-Object System.Drawing.Drawing2D.PathGradientBrush $halo
    $glow.CenterColor = [System.Drawing.Color]::FromArgb(110, 247, 169, 40)
    $glow.SurroundColors = [System.Drawing.Color[]]@([System.Drawing.Color]::FromArgb(0, 247, 169, 40))
    $g.FillPath($glow, $halo)
    $amber = New-Object System.Drawing.SolidBrush (Color "#F7A928")
    $r2 = 54 * $s * $bold
    $g.FillEllipse($amber, (512 * $s - $r2), (186 * $s - $r2), 2 * $r2, 2 * $r2)

    $g.Dispose()
    return $bmp
}

function PngBytes($bmp) {
    $ms = New-Object System.IO.MemoryStream
    $bmp.Save($ms, [System.Drawing.Imaging.ImageFormat]::Png)
    return , $ms.ToArray()
}

$master = Draw 1024
function Sized([int]$px) {
    if ($px -ge 64) {
        $b = New-Object System.Drawing.Bitmap $px, $px
        $g = [System.Drawing.Graphics]::FromImage($b)
        $g.InterpolationMode = [System.Drawing.Drawing2D.InterpolationMode]::HighQualityBicubic
        $g.DrawImage($master, 0, 0, $px, $px)
        $g.Dispose()
        return $b
    }
    return Draw $px   # small sizes drawn directly: sharper edges than scaling down
}

# --- window icon
$resDir = Join-Path $root "src\main\resources\icons"
New-Item -ItemType Directory -Force $resDir | Out-Null
(Sized 256).Save((Join-Path $resDir "aerie.png"), [System.Drawing.Imaging.ImageFormat]::Png)

# --- Windows .ico: header, directory, then PNG data for each size
$icoSizes = 16, 24, 32, 48, 64, 128, 256
$images = $icoSizes | ForEach-Object { , (PngBytes (Sized $_)) }
$ico = New-Object System.IO.MemoryStream
$w = New-Object System.IO.BinaryWriter $ico
$w.Write([UInt16]0); $w.Write([UInt16]1); $w.Write([UInt16]$icoSizes.Count)
$offset = 6 + 16 * $icoSizes.Count
for ($i = 0; $i -lt $icoSizes.Count; $i++) {
    $px = $icoSizes[$i]; $dim = if ($px -ge 256) { 0 } else { $px }
    $w.Write([byte]$dim); $w.Write([byte]$dim); $w.Write([byte]0); $w.Write([byte]0)
    $w.Write([UInt16]1); $w.Write([UInt16]32)
    $w.Write([UInt32]$images[$i].Length); $w.Write([UInt32]$offset)
    $offset += $images[$i].Length
}
foreach ($img in $images) { $w.Write($img) }
$w.Flush()
[System.IO.File]::WriteAllBytes((Join-Path $root "packaging\aerie.ico"), $ico.ToArray())

# --- macOS .icns: big-endian; each entry is a 4-letter type, its length, then its data.
# Laid out like Apple's iconutil: 16 and 32 px as classic RGB bitmaps with an 8-bit mask (is32/s8mk, il32/l8mk),
# everything else as PNG in the types macOS reads PNG from (ic07-ic14; ic11-ic14 are the Retina 2x sizes).
# PNG in icp4/icp5/icp6 (16-64 px) is not read reliably: Activity Monitor and Finder lists showed a generic picture.
function BE([int]$v) { $b = [BitConverter]::GetBytes([UInt32]$v); [Array]::Reverse($b); return , $b }
$entries = New-Object System.IO.MemoryStream
function Entry([string]$type, [byte[]]$data) {
    $entries.Write([Text.Encoding]::ASCII.GetBytes($type), 0, 4)
    $len = BE ($data.Length + 8); $entries.Write($len, 0, 4)
    $entries.Write($data, 0, $data.Length)
}
# is32/il32: the red, then green, then blue plane, each packed in literal runs (a count byte n-1, then n bytes).
function RgbAndMask([int]$px) {
    $bmp = Sized $px
    $rgb = New-Object System.IO.MemoryStream
    $mask = New-Object byte[] ($px * $px)
    foreach ($channel in 0, 1, 2) {
        $plane = New-Object byte[] ($px * $px)
        for ($y = 0; $y -lt $px; $y++) {
            for ($x = 0; $x -lt $px; $x++) {
                $c = $bmp.GetPixel($x, $y)
                $plane[$y * $px + $x] = switch ($channel) { 0 { $c.R } 1 { $c.G } 2 { $c.B } }
                $mask[$y * $px + $x] = $c.A
            }
        }
        for ($i = 0; $i -lt $plane.Length; $i += 128) {
            $n = [Math]::Min(128, $plane.Length - $i)
            $rgb.WriteByte([byte]($n - 1))
            $rgb.Write($plane, $i, $n)
        }
    }
    return @(, $rgb.ToArray()), @(, $mask)
}
$small = RgbAndMask 16
Entry "is32" $small[0][0]; Entry "s8mk" $small[1][0]
$large = RgbAndMask 32
Entry "il32" $large[0][0]; Entry "l8mk" $large[1][0]
$icnsPng = [ordered]@{ "ic11" = 32; "ic12" = 64; "ic07" = 128; "ic13" = 256; "ic08" = 256; "ic14" = 512; "ic09" = 512; "ic10" = 1024 }
foreach ($t in $icnsPng.Keys) { Entry $t (PngBytes (Sized $icnsPng[$t])) }
$icns = New-Object System.IO.MemoryStream
$icns.Write([Text.Encoding]::ASCII.GetBytes("icns"), 0, 4)
$total = BE ($entries.Length + 8); $icns.Write($total, 0, 4)
$entries.WriteTo($icns)
[System.IO.File]::WriteAllBytes((Join-Path $root "packaging\aerie.icns"), $icns.ToArray())

# --- previews for looking at the design (not packaged)
if ($env:AERIE_ICON_PREVIEW) {
    $master.Save((Join-Path $env:AERIE_ICON_PREVIEW "aerie-1024.png"), [System.Drawing.Imaging.ImageFormat]::Png)
    foreach ($px in 16, 32, 48) { (Sized $px).Save((Join-Path $env:AERIE_ICON_PREVIEW "aerie-$px.png"), [System.Drawing.Imaging.ImageFormat]::Png) }
}

"Icons written: packaging\aerie.ico, packaging\aerie.icns, src\main\resources\icons\aerie.png"
