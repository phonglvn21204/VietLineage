param([switch]$InfrastructureOnly)

$ErrorActionPreference = 'Stop'
$projectRoot = Split-Path -Parent $PSScriptRoot
$localEnvPath = Join-Path $projectRoot '.env.docker'

if (-not (Test-Path -LiteralPath $localEnvPath)) {
    $existingVolumes = & docker volume ls --filter 'label=com.docker.compose.project=vietlineage-local' --format '{{.Name}}'
    if ($LASTEXITCODE -ne 0) { throw 'Start Docker Desktop before running this script.' }
    if ($existingVolumes) { throw 'Local data already exists. Restore its original .env.docker before starting.' }
    function New-LocalValue {
        $bytes = New-Object byte[] 32
        $generator = [System.Security.Cryptography.RandomNumberGenerator]::Create()
        try { $generator.GetBytes($bytes) } finally { $generator.Dispose() }
        return ([BitConverter]::ToString($bytes)).Replace('-', '').ToLowerInvariant()
    }
    $settings = @(
        '# Generated local credentials; do not commit or reuse in production.',
        "LOCAL_DB_PASSWORD=$(New-LocalValue)",
        "LOCAL_MINIO_PASSWORD=$(New-LocalValue)",
        "LOCAL_JWT_SECRET=$(New-LocalValue)",
        "LOCAL_OTP_PEPPER=$(New-LocalValue)",
        "LOCAL_DEMO_PASSWORD=Demo1$(New-LocalValue)",
        'LOCAL_DB_PORT=15432',
        'LOCAL_MINIO_API_PORT=19000',
        'LOCAL_MINIO_CONSOLE_PORT=19001',
        'LOCAL_API_PORT=18080'
    )
    [IO.File]::WriteAllLines($localEnvPath, $settings, [Text.UTF8Encoding]::new($false))
}

Push-Location $projectRoot
try {
    & docker compose --env-file $localEnvPath config --quiet
    if ($LASTEXITCODE -ne 0) { throw 'Invalid local Compose configuration.' }
    if ($InfrastructureOnly) {
        & docker compose --env-file $localEnvPath up -d --build postgres minio minio-init
    } else {
        & docker compose --env-file $localEnvPath up -d --build
    }
    if ($LASTEXITCODE -ne 0) { throw 'Local stack startup failed.' }
    $completionService = if ($InfrastructureOnly) { 'minio-init' } else { 'seed' }
    $completionId = & docker compose --env-file $localEnvPath ps --all --quiet $completionService
    if ($LASTEXITCODE -ne 0 -or -not $completionId) { throw "$completionService container was not created." }
    $completionExit = & docker wait $completionId
    if ($LASTEXITCODE -ne 0 -or $completionExit -ne '0') { throw "$completionService failed; inspect docker compose logs." }
    Write-Output "Local stack ready. Credentials: $localEnvPath"
} finally {
    Pop-Location
}
