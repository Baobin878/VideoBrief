$ErrorActionPreference = 'Stop'
$projectRoot = Split-Path -Parent $PSScriptRoot
Set-Location (Join-Path $projectRoot 'client')

if (-not (Test-Path -LiteralPath 'node_modules')) {
    & npm.cmd install
}
& npm.cmd run dev
