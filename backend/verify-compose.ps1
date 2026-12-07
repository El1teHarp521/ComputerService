$ErrorActionPreference = 'Stop'
Push-Location $PSScriptRoot
try {
    docker compose config --quiet
    if ($LASTEXITCODE -ne 0) { exit $LASTEXITCODE }
    docker compose ps
    exit $LASTEXITCODE
} finally {
    Pop-Location
}
