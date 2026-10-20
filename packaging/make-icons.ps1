<#
  Draws Tasker's icon and writes it in the formats the packages need:
    packaging/tasker.ico    (Windows: 16, 24, 32, 48, 64, 128, 256 px, PNG-compressed entries)
    packaging/tasker.icns   (macOS: 16 to 1024 px, PNG entries)
    src/main/resources/icons/tasker.png  (window icon, 256 px)
  The design: a dark rounded tile with three board columns; the middle one holds a card waiting for input (amber).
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

function Draw([int]$size) {
    $bmp = New-Object System.Drawing.Bitmap $size, $size, ([System.Drawing.Imaging.PixelFormat]::Format32bppArgb)
    $g = [System.Drawing.Graphics]::FromImage($bmp)
    $g.SmoothingMode = [System.Drawing.Drawing2D.SmoothingMode]::AntiAlias
    $g.PixelOffsetMode = [System.Drawing.Drawing2D.PixelOffsetMode]::HighQuality
    $g.Clear([System.Drawing.Color]::Transparent)
    $s = $size / 1024.0

    # Tile: dark, slightly lighter at the top.
    $tile = RoundedRect (40 * $s) (40 * $s) (944 * $s) (944 * $s) (200 * $s)
    $grad = New-Object System.Drawing.Drawing2D.LinearGradientBrush((New-Object System.Drawing.PointF 0, 0), (New-Object System.Drawing.PointF 0, $size), (Color "#232833"), (Color "#0E1014"))
    $g.FillPath($grad, $tile)

    # Three board columns.
    $colW = 228; $gap = 44; $left = (1024 - (3 * $colW + 2 * $gap)) / 2; $top = 210; $h = 604
    $boardBrush = New-Object System.Drawing.SolidBrush (Color "#2B3240")
    $cardBrush = New-Object System.Drawing.SolidBrush (Color "#4C8DF6")
    $mutedCard = New-Object System.Drawing.SolidBrush (Color "#3A4252")
    $amber = New-Object System.Drawing.SolidBrush (Color "#F59E0B")
    $cards = @(@(2, 0), @(1, 1), @(3, 0))   # cards per column, and whether the column holds the waiting card
    for ($i = 0; $i -lt 3; $i++) {
        $x = $left + $i * ($colW + $gap)
        $g.FillPath($boardBrush, (RoundedRect ($x * $s) ($top * $s) ($colW * $s) ($h * $s) (44 * $s)))
        $cy = $top + 34
        for ($c = 0; $c -lt $cards[$i][0]; $c++) {
            $brush = if ($i -eq 0) { $cardBrush } else { $mutedCard }
            $g.FillPath($brush, (RoundedRect (($x + 26) * $s) ($cy * $s) (($colW - 52) * $s) (120 * $s) (24 * $s)))
            $cy += 148
        }
        if ($cards[$i][1] -eq 1) {
            # The waiting card: amber, with a ring so it reads at small sizes.
            $g.FillPath($amber, (RoundedRect (($x + 26) * $s) ($cy * $s) (($colW - 52) * $s) (120 * $s) (24 * $s)))
        }
    }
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
(Sized 256).Save((Join-Path $resDir "tasker.png"), [System.Drawing.Imaging.ImageFormat]::Png)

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
[System.IO.File]::WriteAllBytes((Join-Path $root "packaging\tasker.ico"), $ico.ToArray())

# --- macOS .icns: big-endian; each entry is a 4-letter type, its length, then PNG data
function BE([int]$v) { $b = [BitConverter]::GetBytes([UInt32]$v); [Array]::Reverse($b); return , $b }
$icnsTypes = [ordered]@{ "icp4" = 16; "icp5" = 32; "icp6" = 64; "ic07" = 128; "ic08" = 256; "ic09" = 512; "ic10" = 1024 }
$entries = New-Object System.IO.MemoryStream
foreach ($t in $icnsTypes.Keys) {
    $png = PngBytes (Sized $icnsTypes[$t])
    $entries.Write([Text.Encoding]::ASCII.GetBytes($t), 0, 4)
    $len = BE ($png.Length + 8); $entries.Write($len, 0, 4)
    $entries.Write($png, 0, $png.Length)
}
$icns = New-Object System.IO.MemoryStream
$icns.Write([Text.Encoding]::ASCII.GetBytes("icns"), 0, 4)
$total = BE ($entries.Length + 8); $icns.Write($total, 0, 4)
$entries.WriteTo($icns)
[System.IO.File]::WriteAllBytes((Join-Path $root "packaging\tasker.icns"), $icns.ToArray())

"Icons written: packaging\tasker.ico, packaging\tasker.icns, src\main\resources\icons\tasker.png"
