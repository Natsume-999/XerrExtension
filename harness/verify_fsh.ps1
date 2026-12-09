Add-Type -AssemblyName System.IO.Compression.FileSystem
$pack = Join-Path (Get-Location) "plugins\XerrExtension\generated\resource_pack.zip"
$z = [System.IO.Compression.ZipFile]::OpenRead($pack)

function Read-Entry($zip, $name) {
    $e = $zip.GetEntry($name); if (-not $e) { return $null }
    $r = New-Object System.IO.StreamReader($e.Open()); $t = $r.ReadToEnd(); $r.Close(); return $t
}

$shaders = $z.Entries | Where-Object { $_.FullName -match "/shaders/core/(text|rendertype_text)\.fsh$" } | Select-Object -ExpandProperty FullName

foreach ($n in $shaders) {
    $t = Read-Entry $z $n
    $mainAt = $t.IndexOf("void main()")
    $braceAt = $t.IndexOf("{", $mainAt)
    $depth = 0; $mainEnd = -1
    for ($i = $braceAt; $i -lt $t.Length; $i++) {
        $c = $t[$i]
        if ($c -eq '{') { $depth++ }
        elseif ($c -eq '}') { $depth--; if ($depth -eq 0) { $mainEnd = $i; break } }
    }
    $g = $t.IndexOf("if (xeeMarker(color)) discard;")
    $insideMain = ($g -gt $braceAt) -and ($g -lt $mainEnd)

    # what comes right after the guard
    $nl = $t.IndexOf("`n", $g)
    $after = $t.Substring($nl + 1, [Math]::Min(240, $t.Length - $nl - 1))
    $after = ($after -split "`n" | Select-Object -First 6) -join " / "

    "=== {0}" -f $n
    "    main[{0}..{1}]  guard={2}  insideMain={3}" -f $braceAt, $mainEnd, $g, $insideMain
    "    after: {0}" -f $after
}

$z.Dispose()