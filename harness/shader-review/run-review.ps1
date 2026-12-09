param(
    [string]$XerrRoot,
    [string]$VanillaFixtures,
    [Parameter(Mandatory = $true)][string]$LwjglRoot,
    [string]$LwjglVersion = '3.3.3',
    [string]$GradleCache = (Join-Path $(if ($env:GRADLE_USER_HOME) { $env:GRADLE_USER_HOME } else { Join-Path $env:USERPROFILE '.gradle' }) 'caches\modules-2\files-2.1')
)
$ErrorActionPreference = 'Stop'
$projectRoot = (Resolve-Path (Join-Path $PSScriptRoot '..\..')).Path
if (!$XerrRoot) { $XerrRoot = Join-Path $projectRoot '..\..\plugins\Xerr\generated\resource_pack' }
if (!$VanillaFixtures) { $VanillaFixtures = Join-Path $projectRoot '..\_rafter\rafter-main\project\pack\src\main\resources\shaders\client' }
$outputRoot = Join-Path $projectRoot 'build\shader-review'
$javaClasses = Join-Path $outputRoot 'java-classes'
$kotlinClasses = Join-Path $outputRoot 'kotlin-classes'
$sourceRoot = Join-Path $projectRoot 'src\main\kotlin\com\beautiful\xerr\extension'

function Find-CachedJar($Group, $Artifact, $Version) {
    $location = Join-Path $GradleCache "$Group\$Artifact\$Version"
    $jar = Get-ChildItem -Path $location -Recurse -Filter "$Artifact-$Version.jar" -File | Select-Object -First 1
    if (!$jar) { throw "Missing cached dependency $Group`:$Artifact`:$Version" }
    return $jar.FullName
}
$KotlinStdlib = Find-CachedJar 'org.jetbrains.kotlin' 'kotlin-stdlib' '2.2.20'
$compilerPath = @(
    (Find-CachedJar 'org.jetbrains.kotlin' 'kotlin-compiler-embeddable' '2.2.20'),
    $KotlinStdlib,
    (Find-CachedJar 'org.jetbrains.kotlin' 'kotlin-script-runtime' '2.2.20'),
    (Find-CachedJar 'org.jetbrains.kotlin' 'kotlin-reflect' '1.6.10'),
    (Find-CachedJar 'org.jetbrains.kotlinx' 'kotlinx-coroutines-core-jvm' '1.8.0'),
    (Find-CachedJar 'org.jetbrains' 'annotations' '13.0')
) -join [IO.Path]::PathSeparator
& java -cp $compilerPath org.jetbrains.kotlin.cli.jvm.K2JVMCompiler -no-stdlib -no-reflect -jvm-target 21 `
    -cp $KotlinStdlib -d $kotlinClasses (Join-Path $sourceRoot 'shader\ShaderInjector.kt')
if ($LASTEXITCODE -ne 0) { throw "Shader Kotlin compilation failed with exit $LASTEXITCODE" }
$jars = @('lwjgl', 'lwjgl-glfw', 'lwjgl-opengl') | ForEach-Object {
    (Resolve-Path (Join-Path $LwjglRoot "$_\$LwjglVersion\$_-$LwjglVersion.jar")).Path
    (Resolve-Path (Join-Path $LwjglRoot "$_\$LwjglVersion\$_-$LwjglVersion-natives-windows.jar")).Path
}
$classPath = ($jars + @($kotlinClasses, $KotlinStdlib, $javaClasses)) -join [IO.Path]::PathSeparator
New-Item -Path $javaClasses -ItemType Directory -Force | Out-Null
& javac -encoding UTF-8 -cp $classPath -d $javaClasses (Join-Path $PSScriptRoot 'ShaderCompileReview.java')
if ($LASTEXITCODE -ne 0) { throw "javac failed with exit $LASTEXITCODE" }
& java -cp $classPath ShaderCompileReview (Resolve-Path $XerrRoot).Path (Resolve-Path $VanillaFixtures).Path $outputRoot
if ($LASTEXITCODE -ne 0) { throw "ShaderCompileReview failed with exit $LASTEXITCODE" }
