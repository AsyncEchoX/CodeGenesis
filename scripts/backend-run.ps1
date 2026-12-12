$ErrorActionPreference = "Stop"
if (-not $env:JAVA_HOME) { throw "Set JAVA_HOME to JDK 21 first." }
$env:MAVEN_SKIP_RC = "1"
$env:PATH = "$env:JAVA_HOME\bin;$env:PATH"
Set-Location -LiteralPath (Join-Path $PSScriptRoot "..\CodeGenesis-backend")
$jar = "target\CodeGenesis-0.0.1-SNAPSHOT.jar"
if (Test-Path -LiteralPath $jar) { java -jar $jar } else { mvn spring-boot:run }
