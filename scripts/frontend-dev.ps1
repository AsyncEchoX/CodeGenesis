# 前端启动脚本
$ErrorActionPreference = "Stop"
Set-Location -LiteralPath (Join-Path $PSScriptRoot "..\CodeGenesis-frontend")
npm.cmd run dev
