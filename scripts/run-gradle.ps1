param(
    [Parameter(ValueFromRemainingArguments=$true)]
    [string[]]$GradleArgs
)

$ErrorActionPreference = "Stop"
$proj = Split-Path -Parent $PSScriptRoot
Set-Location $proj
$env:JAVA_HOME = "C:\Program Files\Android\Android Studio\jbr"

$tsPath = "$env:USERPROFILE\.gemini\antigravity\brain\27ab74fb-0005-4d48-a633-e3f2290edc92\scratch\gradle_truststore.jks"
$proxyArgs = @()
if ($env:SSL_CERT_FILE -and (Test-Path $env:SSL_CERT_FILE)) {
    if (-not (Test-Path $tsPath)) {
        Copy-Item "$env:JAVA_HOME\lib\security\cacerts" $tsPath -Force
        & "$env:JAVA_HOME\bin\keytool.exe" -importcert -noprompt -alias env_proxy_ca -file $env:SSL_CERT_FILE -keystore $tsPath -storepass changeit 2>&1 | Out-Null
    }
    $proxyUri = [System.Uri]$env:https_proxy
    $proxyArgs = @(
        "-Djavax.net.ssl.trustStore=$tsPath",
        "-Djavax.net.ssl.trustStorePassword=changeit",
        "-DsystemProp.javax.net.ssl.trustStore=$tsPath",
        "-DsystemProp.javax.net.ssl.trustStorePassword=changeit",
        "-DsystemProp.http.proxyHost=$($proxyUri.Host)",
        "-DsystemProp.http.proxyPort=$($proxyUri.Port)",
        "-DsystemProp.https.proxyHost=$($proxyUri.Host)",
        "-DsystemProp.https.proxyPort=$($proxyUri.Port)"
    )
}

& "$proj\gradlew.bat" @GradleArgs @proxyArgs --no-daemon
exit $LASTEXITCODE
