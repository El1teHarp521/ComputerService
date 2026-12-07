$ErrorActionPreference = 'Stop'
$envPath = Join-Path $PSScriptRoot '.env'
if (Test-Path -LiteralPath $envPath) {
    return
}

function New-RandomBytes([int]$Length) {
    $bytes = New-Object byte[] $Length
    $rng = [Security.Cryptography.RandomNumberGenerator]::Create()
    try {
        $rng.GetBytes($bytes)
        return ,$bytes
    } finally {
        $rng.Dispose()
    }
}

$dbPassword = [Convert]::ToBase64String((New-RandomBytes 24))
$jwtSecret = [Convert]::ToBase64String((New-RandomBytes 48))
$adminSuffix = [BitConverter]::ToString((New-RandomBytes 16)).Replace('-', '').ToLowerInvariant()
$template = [IO.File]::ReadAllText((Join-Path $PSScriptRoot '.env.example'))
$content = $template -replace '(?m)^POSTGRES_PASSWORD=(?=\r?$)', "POSTGRES_PASSWORD=$dbPassword" `
                     -replace '(?m)^JWT_SECRET_BASE64=(?=\r?$)', "JWT_SECRET_BASE64=$jwtSecret" `
                     -replace '(?m)^BOOTSTRAP_ADMIN_PASSWORD=(?=\r?$)', "BOOTSTRAP_ADMIN_PASSWORD=Aa1!$adminSuffix"
$bytes = [Text.Encoding]::UTF8.GetBytes($content)
$file = [IO.File]::Open($envPath, [IO.FileMode]::CreateNew, [IO.FileAccess]::Write)
try {
    $file.Write($bytes, 0, $bytes.Length)
} finally {
    $file.Dispose()
}
