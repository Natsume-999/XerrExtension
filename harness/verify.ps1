Add-Type -AssemblyName System.IO.Compression.FileSystem
$ErrorActionPreference = "Stop"

$pack = "C:\Users\Admin\Desktop\shengcunfu\plugins\XerrExtension\generated\resource_pack.zip"
$pack = Join-Path (Get-Location) "plugins\XerrExtension\generated\resource_pack.zip"
$xerr = Join-Path (Get-Location) "plugins\Xerr\generated\resource_pack.zip"

function Read-Entry($zip, $name) {
    $e = $zip.GetEntry($name); if (-not $e) { return $null }
    $r = New-Object System.IO.StreamReader($e.Open()); $t = $r.ReadToEnd(); $r.Close(); return $t
}

$z = [System.IO.Compression.ZipFile]::OpenRead($pack)
$zx = [System.IO.Compression.ZipFile]::OpenRead($xerr)

"== 1. pack.mcmeta identical to Xerr's? =="
$m1 = Read-Entry $z "pack.mcmeta"
$m2 = Read-Entry $zx "pack.mcmeta"
"   identical = " + ($m1 -eq $m2)
"   len = " + $m1.Length
"   head = " + $m1.Substring(0, [Math]::Min(220, $m1.Length))

"`n== 2. shader injection =="
$shaders = $z.Entries | Where-Object { $_.FullName -match "/shaders/core/(text|rendertype_text)\.(vsh|fsh)$" } | Select-Object -ExpandProperty FullName
$okV = 0; $okF = 0; $bad = @()
foreach ($n in $shaders) {
    $t = Read-Entry $z $n
    $isV = $n.EndsWith(".vsh")
    $mark = if ($isV) { "=== XerrExtension hover ===" } else { "=== XerrExtension marker ===" }
    $has = $t.Contains($mark)
    if ($has) { if ($isV) { $okV++ } else { $okF++ } } else { $bad += $n }
    $open = ([regex]::Matches($t, "\{")).Count
    $close = ([regex]::Matches($t, "\}")).Count
    $bal = if ($open -eq $close) { "OK" } else { "MISMATCH $open/$close" }
    "   {0,-70} inject={1,-6} braces={2}" -f $n, $has, $bal
}
"   -> vsh injected $okV, fsh injected $okF, failed $($bad.Count)"

"`n== 3. vertex: offset from injection to anchor =="
foreach ($n in ($shaders | Where-Object { $_ -like "*.vsh" })) {
    $t = Read-Entry $z $n
    $idx = $t.IndexOf("=== XerrExtension hover ===")
    if ($idx -lt 0) { continue }
    $after = $t.Substring($idx)
    $anchor = "gl_Position = ProjMat * ModelViewMat * vec4(pos, 1.0);"
    $posIdx = $after.IndexOf($anchor)
    $tail = $after.Substring($posIdx + $anchor.Length)
    $tail = $tail.Substring(0, [Math]::Min(60, $tail.Length)) -replace "`r?`n", " / "
    "   {0,-58} dist={1,-5} tail={2}" -f $n, $posIdx, $tail
}

"`n== 4. fragment: guard before all output branches? =="
foreach ($n in ($shaders | Where-Object { $_ -like "*.fsh" })) {
    $t = Read-Entry $z $n
    $g = $t.IndexOf("if (xeeMarker(color)) discard;")
    if ($g -lt 0) { continue }
    $fin = $t.IndexOf("xerrFinishFragment(color);")
    $frag = $t.IndexOf("fragColor =")
    $order = (($fin -lt 0) -or ($g -lt $fin)) -and (($frag -lt 0) -or ($g -lt $frag))
    "   {0,-58} guard={1,-6} finish={2,-6} fragColor={3,-6} orderOK={4}" -f $n, $g, $fin, $frag, $order
}

"`n== 5. font + textures =="
$font = Read-Entry $z "assets/minecraft/font/default_extension.json"
"   default_extension.json exists = " + ($font -ne $null) + "  len = " + $font.Length
"   providers = " + ([regex]::Matches($font, '"type":"bitmap"')).Count
$pngs = $z.Entries | Where-Object { $_.FullName -like "assets/minecraft/textures/font/default_extension/*" }
"   png count = " + $pngs.Count
$pngs | ForEach-Object { "      {0}  ({1} bytes)" -f ($_.FullName -replace "assets/minecraft/textures/font/default_extension/", ""), $_.Length }

"`n== 6. Xerr content preserved? =="
$missing = @()
foreach ($e in $zx.Entries) {
    if ($e.FullName.EndsWith("/")) { continue }
    if (-not $z.GetEntry($e.FullName)) { $missing += $e.FullName }
}
"   Xerr entries = " + $zx.Entries.Count + ", missing = " + $missing.Count
if ($missing.Count -gt 0) { $missing | Select-Object -First 10 | ForEach-Object { "      missing: $_" } }
"   total entries in our pack = " + $z.Entries.Count

"`n== 7. 26.3 client activation test (format 97.1) =="
$meta = Read-Entry $z "pack.mcmeta"
$ov = [regex]::Match($meta, '"directory":"v260300","min_format":\[(\d+),(\d+)\],"max_format":\[(\d+),(\d+)\]')
"   v260300 overlay matched: " + $ov.Success
"   shader for 26.3 present: " + ($z.GetEntry("v260300/assets/minecraft/shaders/core/text.vsh") -ne $null)
"   text.vsh size = " + $z.GetEntry("v260300/assets/minecraft/shaders/core/text.vsh").Length

$z.Dispose(); $zx.Dispose()