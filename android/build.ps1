[CmdletBinding()]
param(
 [string]$JdkPath = $env:JAVA_HOME,
 [string]$AndroidSdk = $env:ANDROID_HOME,
 [string]$ToolsPath, [string]$PlatformJar,
 [string]$SigningDir = "$env:LOCALAPPDATA\CodexLink-Universal\signing",
 [switch]$Unsigned
)
$ErrorActionPreference = "Stop"
if (!$JdkPath) {throw "Set JAVA_HOME or pass -JdkPath (JDK 21)."}
if (!$ToolsPath) {$ToolsPath = "$AndroidSdk\build-tools\36.0.0"}
if (!$PlatformJar) {$PlatformJar = "$AndroidSdk\platforms\android-36\android.jar"}
$JdkPath=(Resolve-Path -LiteralPath $JdkPath).Path
$java="$JdkPath\bin\java.exe"
$tools=(Resolve-Path -LiteralPath $ToolsPath).Path
$jar=(Resolve-Path -LiteralPath $PlatformJar).Path
$out=Join-Path "$PSScriptRoot\build" ('stage-' + [DateTime]::Now.ToString('yyyyMMddHHmmssfff'))
$keys = $ExecutionContext.SessionState.Path.GetUnresolvedProviderPathFromPSPath($SigningDir)
$cert = "$keys\release.p12"
$passPath = "$keys\local.dpapi"
$apk = "$out\CodexLink-Universal.apk"
function Assert-BuildResult([string]$stage) {
 if ($LASTEXITCODE -ne 0) { throw "Failed at $stage ($LASTEXITCODE)" }
}
foreach ($path in @($out,"$out\gen","$out\classes","$out\dex")) {
 New-Item -Path $path -ItemType Directory | Out-Null
}
Push-Location $out
try {
 & "$tools\aapt2.exe" compile --dir "$PSScriptRoot\res" -o res.zip
 Assert-BuildResult 'compile resources'
 & "$tools\aapt2.exe" link --manifest "$PSScriptRoot\AndroidManifest.xml" --java gen -A "$PSScriptRoot\assets" -I $jar --min-sdk-version 26 --target-sdk-version 36 -o base.apk res.zip
 Assert-BuildResult 'link'
 $sources = @(Get-ChildItem -LiteralPath "$PSScriptRoot\src","$out\gen" -File -Recurse -Filter "*.java" | ForEach-Object { $_.FullName })
 & "$JdkPath\bin\javac.exe" "-J-Duser.language=en" -encoding UTF-8 -source 8 -target 8 -Xlint:-options -bootclasspath "$tools\core-lambda-stubs.jar;$jar" -g:none -d classes $sources
 Assert-BuildResult 'javac'
 & "$JdkPath\bin\jar.exe" cf classes.jar -C classes .
 Assert-BuildResult 'jar'
 & $java -Xmx768m -cp "$tools\lib\d8.jar" com.android.tools.r8.D8 --release --min-api 26 --lib $jar --output dex classes.jar
 Assert-BuildResult 'd8'
 Copy-Item -LiteralPath 'dex\classes.dex' -Destination 'classes.dex'
 & "$tools\aapt.exe" add base.apk classes.dex
 Assert-BuildResult 'package'
 & "$tools\zipalign.exe" -p 4 base.apk aligned.apk
 Assert-BuildResult 'zipalign'
 if ($Unsigned) { Write-Output "Unsigned build: $out\aligned.apk"; return }
 if (!(Test-Path -LiteralPath $keys)) {
    New-Item -Path $keys -ItemType Directory | Out-Null
    $sid = [Security.Principal.WindowsIdentity]::GetCurrent().User.Value
    & icacls.exe $keys /inheritance:r /grant:r "*$($sid):(OI)(CI)F" | Out-Null
    Assert-BuildResult 'restrict local signing directory'
 }
 if (!(Test-Path -LiteralPath $passPath)) {
    if (Test-Path -LiteralPath $cert) {throw "Missing local signing password"}
    $random=New-Object byte[] 36
    $rng=[Security.Cryptography.RandomNumberGenerator]::Create()
    $rng.GetBytes($random)
    $rng.Dispose()
    ConvertTo-SecureString ([Convert]::ToBase64String($random)) -AsPlainText -Force | ConvertFrom-SecureString | Set-Content -LiteralPath $passPath -Encoding ASCII
    [Array]::Clear($random,0,$random.Length)
 }
 $secure=Get-Content -LiteralPath $passPath | ConvertTo-SecureString
 $env:CODEXLINK_BUILD_SECRET = [System.Net.NetworkCredential]::new('local', $secure).Password
 try {
    if (!(Test-Path -LiteralPath $cert)) {
       & "$JdkPath\bin\keytool.exe" -genkeypair -noprompt -alias codexlink -keyalg RSA -keysize 3072 -validity 10000 -storetype PKCS12 -dname "CN=CodexLink Universal" -keystore $cert -storepass:env CODEXLINK_BUILD_SECRET
       Assert-BuildResult 'generate local signing key'
    }
    & $java -jar "$tools\lib\apksigner.jar" sign --ks $cert --ks-key-alias codexlink --ks-pass env:CODEXLINK_BUILD_SECRET --v4-signing-enabled false --out $apk aligned.apk
    Assert-BuildResult 'sign'
 } finally {
    [Environment]::SetEnvironmentVariable('CODEXLINK_BUILD_SECRET',$null,'Process')
 }
 & $java -jar "$tools\lib\apksigner.jar" verify --verbose --print-certs $apk
 Assert-BuildResult 'signature'
 & "$tools\zipalign.exe" -c 4 $apk
 Assert-BuildResult 'alignment'
 & "$tools\aapt2.exe" dump badging $apk | Select-String "package:|sdkVersion|targetSdkVersion|application-label:|launchable-activity|uses-permission" | ForEach-Object {$_.Line}
 Assert-BuildResult 'manifest checks'
 Get-FileHash -LiteralPath $apk -Algorithm SHA256 | Format-List
} finally { Pop-Location }
