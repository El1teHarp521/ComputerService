param([int]$WaitTimeoutSeconds = 180)

$ErrorActionPreference = 'Stop'
Push-Location $PSScriptRoot
try {
    & ./init-env.ps1
    docker compose up --build --wait --wait-timeout $WaitTimeoutSeconds
    exit $LASTEXITCODE
} finally {
    Pop-Location
}
