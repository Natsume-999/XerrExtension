Add-Type -AssemblyName System.IO.Compression.FileSystem
Add-Type -AssemblyName System.Drawing
$pack = Join-Path (Get-Location) "plugins\XerrExtension\generated\resource_pack.zip"
$z = [System.IO.Compression.ZipFile]::OpenRead($pack)
$e = $z.GetEntry("assets/minecraft/textures/font/default_extension/menu/inbox.png")
$ms = New-Object System.IO.MemoryStream
$s = $e.Open(); $s.CopyTo($ms); $s.Close(); $ms.Position = 0
$bmp = [System.Drawing.Bitmap]::FromStream($ms)
"size = {0}x{1}" -f $bmp.Width, $bmp.Height
"corner(0,0)      = " + $bmp.GetPixel(0,0).ToArgb().ToString("X8")
"corner(w-1,0)    = " + $bmp.GetPixel($bmp.Width-1,0).ToArgb().ToString("X8")
"corner(0,h-1)    = " + $bmp.GetPixel(0,$bmp.Height-1).ToArgb().ToString("X8")
"corner(w-1,h-1)  = " + $bmp.GetPixel($bmp.Width-1,$bmp.Height-1).ToArgb().ToString("X8")
"ring(11,0)       = " + $bmp.GetPixel(11,0).ToArgb().ToString("X8")
"ring(11,1)       = " + $bmp.GetPixel(11,1).ToArgb().ToString("X8")
"interior(11,11)  = " + $bmp.GetPixel(11,11).ToArgb().ToString("X8")
$bmp.Dispose(); $ms.Dispose(); $z.Dispose()
"`n-- expect: corner 0xFF0B000B / 0xFF0C000C / 0xFF0D000D / 0xFF0E000E, ring 0xFF76D776 --"