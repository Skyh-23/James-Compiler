[CmdletBinding()]
param(
    [string]$Sdk = $(if ($env:ANDROID_HOME) { $env:ANDROID_HOME } else { 'D:\Android\Sdk' }),
    [string]$Jdk = $(if ($env:JAVA_HOME) { $env:JAVA_HOME } else { 'C:\Program Files\Java\jdk-21.0.12' }),
    [string]$Out = (Join-Path $PSScriptRoot 'build'),
    [string]$Dependencies = (Join-Path $PSScriptRoot 'deps'),
    [switch]$Test,
    [switch]$Offline
)
$ErrorActionPreference = 'Stop'
$src=$PSScriptRoot
$bt=Join-Path $Sdk 'build-tools\35.0.0'
$java=Join-Path $Jdk 'bin\java.exe'
$javac=Join-Path $Jdk 'bin\javac.exe'
$jar=Join-Path $Jdk 'bin\jar.exe'
$csc=Join-Path $env:WINDIR 'Microsoft.NET\Framework64\v4.0.30319\csc.exe'
$env:ANDROID_HOME=$Sdk
$env:ANDROID_SDK_ROOT=$Sdk
$env:JAVA_HOME=$Jdk
function New-JamesDirectory([string]$Path) { return [IO.Directory]::CreateDirectory($Path).FullName }
function Invoke-JamesTool([string]$File,[string[]]$Arguments) {
    & $File @Arguments
    if ($LASTEXITCODE -ne 0) { throw "$File exited with code $LASTEXITCODE" }
}
function Get-JamesLibrary([string]$Url,[string]$Digest) {
    $name=$Url.Split('/')[-1]
    $target=Join-Path $Dependencies $name
    if (!(Test-Path -LiteralPath $target -PathType Leaf)) {
        if($Offline) { throw "Missing offline dependency $target" }
        Invoke-WebRequest -Uri $Url -OutFile $target -UseBasicParsing
    }
    if ((Get-FileHash -Algorithm SHA256 -LiteralPath $target).Hash -ne $Digest) { throw "SHA-256 mismatch in $target" }
    return $target
}
function Export-JamesLicense([string]$Archive,[string]$Entry,[string]$Destination) {
    $zip=[IO.Compression.ZipFile]::OpenRead($Archive)
    try { [IO.Compression.ZipFileExtensions]::ExtractToFile($zip.GetEntry($Entry),$Destination,$true) } finally { $zip.Dispose() }
}
Add-Type -AssemblyName System.IO.Compression.FileSystem
$Dependencies=New-JamesDirectory $Dependencies
$Out=New-JamesDirectory $Out
$build=New-JamesDirectory (Join-Path $Out ("work-"+[guid]::NewGuid().ToString('N')))
$dist=New-JamesDirectory (Join-Path $Out 'James Compiler')
$lib=New-JamesDirectory (Join-Path $dist 'lib')
$classes=New-JamesDirectory (Join-Path $build classes)
$licenses=New-JamesDirectory (Join-Path $dist licenses)
$maven='https://repo.maven.apache.org/maven2'
$bc=Get-JamesLibrary "$maven/org/bouncycastle/bcprov-jdk18on/1.87/bcprov-jdk18on-1.87.jar" '12d2d3dd82a9ec15e92ec7c7943ee64f6097c6dc12c07e984f1693b77565b9aa'
$flat=Get-JamesLibrary "$maven/com/formdev/flatlaf/3.8/flatlaf-3.8.jar" '8d8489dee6b9512a669be7670fd2d010f6a7dcfb23b622329ce3c61f8529e76b'
$api=Get-JamesLibrary 'https://dl.google.com/dl/android/maven2/com/android/tools/build/gradle-api/8.7.3/gradle-api-8.7.3.jar' '869adf75ea8f5be7677850f4e70f221a407e7ef28934c58b1d8d1eb21d7fba45'
$asm=Get-JamesLibrary "$maven/org/ow2/asm/asm/9.6/asm-9.6.jar" '3c6fac2424db3d4a853b669f4e3d1d9c3c552235e19a319673f887083c2303a1'
Write-Host 'Building the ML-DSA public verifier'
Invoke-JamesTool $javac @('--release','8','-Xlint:-options','-encoding','UTF-8','-cp',$bc,'-d',"$build\verifier","$src\resources\runtime\PqVerifier.java")
Invoke-JamesTool $jar @('cf',"$build\verify-in.jar",'-C',"$build\verifier",'.')
Invoke-JamesTool $java @('-Xmx1024m','-cp',"$bt\lib\d8.jar",'com.android.tools.r8.R8','--classfile','--release','--no-data-resources','--lib',$Jdk,'--pg-conf',"$src\pqc.pro",'--output',"$classes\pqc.jar","$build\verify-in.jar",$bc)
Write-Host 'Building the Android Gradle plugin asset reader'
Invoke-JamesTool $javac @('--release','17','-encoding','UTF-8','-cp',"$api;$asm",'-d',"$build\plugin","$src\gradle-plugin\AssetReads.java")
Invoke-JamesTool $jar @('cf',"$classes\asset-reads.jar",'-C',"$build\plugin",'.')
Write-Host 'Building the desktop app and CLI'
$files=(Get-ChildItem -LiteralPath "$src\src\james" -File -Filter '*.java').FullName
Invoke-JamesTool $javac (@('--release','17','-encoding','UTF-8','-cp',"$bc;$flat",'-d',$classes,"$src\resources\runtime\PqVerifier.java","$src\resources\runtime\PackageIndex.java","$src\resources\runtime\JmsProgram.java")+$files)
Export-JamesLicense $bc 'META-INF/LICENSE.md' "$classes\BC-LICENSE.txt"
Export-JamesLicense $flat 'META-INF/LICENSE' "$licenses\FlatLaf-Apache-2.0.txt"
Copy-Item -LiteralPath "$classes\BC-LICENSE.txt" -Destination "$licenses\BouncyCastle-MIT.txt" -Force
Copy-Item -LiteralPath $bc,$flat -Destination $lib -Force
Invoke-JamesTool $jar @('cfm',"$lib\james.jar","$src\windows\manifest.mf",'-C',$classes,'.','-C',"$src\resources",'.')
Invoke-JamesTool $javac @('--release','17','-encoding','UTF-8','-cp',"$classes;$flat",'-d',"$build\icon","$src\windows\IconWriter.java")
Invoke-JamesTool $java @('-Djava.awt.headless=true','-cp',"$build\icon;$classes;$flat",'james.IconWriter',"$build\james.ico")
Invoke-JamesTool $csc @('/nologo','/optimize+','/target:winexe','/platform:anycpu','/reference:System.Windows.Forms.dll',"/win32icon:$build\james.ico","/out:$dist\James Compiler.exe","$src\windows\Launcher.cs")
Copy-Item -LiteralPath "$src\windows\james.cmd" -Destination $dist -Force
foreach($doc in @('README.md','SECURITY.md','QUICKSTART.md','TESTS.md','THIRD-PARTY.md','JMS.md')) {
    if(Test-Path -LiteralPath "$src\$doc") { Copy-Item -LiteralPath "$src\$doc" -Destination $dist -Force }
}
Invoke-JamesTool $java @('-jar',"$lib\james.jar",'version')
if($Test) {
    $tests=New-JamesDirectory (Join-Path $build 'tests')
    Invoke-JamesTool $javac @('--release','17','-encoding','UTF-8','-cp',"$lib\james.jar;$bc;$flat",'-d',$tests,"$src\resources\runtime\GuardedLong.java","$src\test\IntegrityTest.java","$src\test\PqTest.java","$src\test\StudioFlow.java","$src\test\ImportTest.java")
    Invoke-JamesTool $java @('-cp',"$tests;$lib\james.jar",'james.IntegrityTest')
    Invoke-JamesTool $java @('-Djava.awt.headless=true','-cp',"$tests;$lib\james.jar",'james.StudioFlow')
    Invoke-JamesTool $java @('-cp',"$tests;$lib\james.jar",'james.ImportTest')
    Invoke-JamesTool $javac @('--release','17','-encoding','UTF-8','-cp',"$lib\james.jar",'-d',$tests,"$src\test\OutputRecoveryTest.java")
    Invoke-JamesTool $java @('-cp',"$tests;$lib\james.jar",'james.OutputRecoveryTest')
    Invoke-JamesTool $javac @('--release','17','-encoding','UTF-8','-cp',"$lib\james.jar;$bc;$flat",'-d',$tests,"$src\resources\runtime\SealedLong.java","$src\test\JmsTest.java","$src\test\SealedLongTest.java","$src\test\JmsBuildTest.java")
    Invoke-JamesTool $java @('-Djava.awt.headless=true','-cp',"$tests;$lib\james.jar",'james.JmsTest')
    Invoke-JamesTool $java @('-jar',"$lib\james.jar",'jms','compile',"$src\resources\templates\Test.jrule","$build\Test.jms")
    Invoke-JamesTool $java @('-cp',"$tests;$lib\james.jar",'io.james.runtime.SealedLongTest',"$build\Test.jms")
    Invoke-JamesTool $java @('-cp',"$tests;$lib\james.jar",'james.JmsBuildTest')
    if(Test-Path -LiteralPath "$src\test\nist.txt"){
        Invoke-JamesTool $java @('-cp',"$tests;$lib\james.jar",'james.PqTest',"$src\test\nist.txt",'roundtrip')
        Invoke-JamesTool $java @('-cp',"$classes\pqc.jar;$tests;$lib\james.jar",'james.PqTest',"$src\test\nist.txt")
    }
}
Write-Host "Ready in $dist"
