param(
    [Parameter(Mandatory=$true)][string]$TestDirectory,
    [string[]]$Commands = @('xext status','xext pack'),
    [string]$ServerJar = 'leaf-26.3-22.jar',
    [int]$PostStartupSeconds = 10
)
$ErrorActionPreference = 'Stop'
$test = (Resolve-Path -LiteralPath $TestDirectory).Path
$info = New-Object Diagnostics.ProcessStartInfo
$info.FileName = 'C:\Program Files\Java\jdk-25\bin\java.exe'
$info.Arguments = '-Xms512m -Xmx1700m -XX:ActiveProcessorCount=4 -Dfile.encoding=UTF-8 -DLeaf.library-download-repo=https://maven.aliyun.com/repository/public -jar "' + $ServerJar + '" nogui'
$info.WorkingDirectory = $test
$info.UseShellExecute = $false
$info.RedirectStandardInput = $true
$info.RedirectStandardOutput = $true
$info.RedirectStandardError = $true
$p = [Diagnostics.Process]::Start($info)
$started = [datetime]::Now
$stdout = $p.StandardOutput.ReadToEndAsync()
$stderr = $p.StandardError.ReadToEndAsync()
$log = Join-Path $test 'logs/latest.log'
$booted = $false
try {
    while (!$p.HasExited -and [datetime]::Now -lt $started.AddSeconds(180)) {
        if ((Test-Path -LiteralPath $log) -and (Get-Item -LiteralPath $log).LastWriteTime -gt $started -and (Select-String -LiteralPath $log -Pattern 'Done \(' -Quiet)) {
            $booted = $true
            break
        }
        Start-Sleep -Seconds 2
    }
    if ($booted) {
        foreach ($command in $Commands) { $p.StandardInput.WriteLine($command) }
        Start-Sleep -Seconds $PostStartupSeconds
    }
} finally {
    if (!$p.HasExited) {
        $p.StandardInput.WriteLine('stop')
        if (!$p.WaitForExit(35000)) { $p.Kill(); $p.WaitForExit() }
    }
    [IO.File]::WriteAllText((Join-Path $test 'smoke-stdout.txt'), $stdout.GetAwaiter().GetResult())
    [IO.File]::WriteAllText((Join-Path $test 'smoke-stderr.txt'), $stderr.GetAwaiter().GetResult())
}
if (Test-Path -LiteralPath $log) {
    Select-String -LiteralPath $log -Pattern 'XerrExtension|Done \(|nightconfig|taboolib|Default frame' | Select-Object -Last 25 | ForEach-Object { $_.Line }
}
if (!$booted -or $p.ExitCode -ne 0) { exit 1 }
