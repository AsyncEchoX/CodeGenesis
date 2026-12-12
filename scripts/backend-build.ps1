$ErrorActionPreference = "Stop"
if (-not $env:JAVA_HOME) { throw "Set JAVA_HOME to JDK 21 first." }
$env:MAVEN_SKIP_RC = "1"
$env:PATH = "$env:JAVA_HOME\bin;$env:PATH"
Set-Location -LiteralPath (Join-Path $PSScriptRoot "..\CodeGenesis-backend")
Write-Host "JAVA_HOME = $env:JAVA_HOME" -ForegroundColor Cyan
mvn -v
mvn -DskipTests clean package
exit $LASTEXITCODE
