param(
    [Parameter(Mandatory = $true)][string]$PgBin,
    [Parameter(Mandatory = $true)][string]$MinioExe,
    [Parameter(Mandatory = $true)][string]$JavaHome,
    [string]$Maven = 'mvn.cmd',
    [string]$OutputRoot = (Join-Path $env:TEMP ('vietlineage-media02-' + [guid]::NewGuid().ToString('N'))),
    [switch]$HttpOnly,
    [switch]$SkipH2
)

$ErrorActionPreference = 'Stop'
$projectRoot = Split-Path -Parent $PSScriptRoot
$OutputRoot = [IO.Path]::GetFullPath($OutputRoot)
$tempRoot = [IO.Path]::GetFullPath($env:TEMP).TrimEnd('\') + '\'
if (-not $OutputRoot.StartsWith($tempRoot, [StringComparison]::OrdinalIgnoreCase)) {
    throw 'OutputRoot must be inside TEMP.'
}
if (Test-Path -LiteralPath $OutputRoot) { throw 'OutputRoot must be new.' }
$PgBin = (Resolve-Path -LiteralPath $PgBin).Path
$MinioExe = (Resolve-Path -LiteralPath $MinioExe).Path
$JavaHome = (Resolve-Path -LiteralPath $JavaHome).Path
$Maven = (Get-Command $Maven -ErrorAction Stop).Source
$java = Join-Path $JavaHome 'bin\java.exe'
$port = 15437
$user = 'vl_media02_test'
$prefix = 'genealogy_media02_' + [guid]::NewGuid().ToString('N')
$httpDb = $prefix + '_http'
$fullDb = $prefix + '_full'
$data = Join-Path $OutputRoot 'postgres-data'
$minioData = Join-Path $OutputRoot 'minio-data'
$environment = @{}
$results = [System.Collections.Generic.List[object]]::new()
$minio = $null
$clusterOwned = $false
$protected = @('pom.xml', 'src/main/resources/application.yml', 'src/main/resources/application-postgres.yml',
    'src/main/resources/db/migration/V1__baseline.sql', 'src/test/resources/event/legacy-baseline/V1__baseline.sql')
$hashes = @{}

function Set-RunEnvironment([string]$Name, [AllowNull()][object]$Value) {
    if (-not $environment.ContainsKey($Name)) {
        $environment[$Name] = [Environment]::GetEnvironmentVariable($Name, 'Process')
    }
    if ($null -eq $Value) {
        Remove-Item -LiteralPath ('Env:' + $Name) -ErrorAction SilentlyContinue
    } else {
        [Environment]::SetEnvironmentVariable($Name, [string]$Value, 'Process')
    }
}

function New-RunSecret {
    $bytes = [byte[]]::new(48)
    $random = [Security.Cryptography.RandomNumberGenerator]::Create()
    try { $random.GetBytes($bytes) } finally { $random.Dispose() }
    return [Convert]::ToBase64String($bytes)
}

function Invoke-Pg([string]$Tool, [string[]]$Arguments) {
    $output = & (Join-Path $PgBin ($Tool + '.exe')) @Arguments 2>&1
    if ($LASTEXITCODE -ne 0) { throw "PostgreSQL tool failed: $Tool" }
    return $output
}

function Use-Postgres([string]$Database) {
    Set-RunEnvironment 'DB_URL' "jdbc:postgresql://127.0.0.1:$port/$Database"
    Set-RunEnvironment 'DB_USER' $user
    Set-RunEnvironment 'DB_PASS' (New-RunSecret)
    Set-RunEnvironment 'SPRING_PROFILES_ACTIVE' 'postgres'
    Set-RunEnvironment 'SPRING_DATASOURCE_URL' $env:DB_URL
    Set-RunEnvironment 'SPRING_DATASOURCE_USERNAME' $user
    Set-RunEnvironment 'SPRING_DATASOURCE_PASSWORD' $env:DB_PASS
    Set-RunEnvironment 'SPRING_DATASOURCE_DRIVER_CLASS_NAME' 'org.postgresql.Driver'
    Set-RunEnvironment 'SPRING_JPA_HIBERNATE_DDL_AUTO' 'validate'
    Set-RunEnvironment 'SPRING_JPA_PROPERTIES_HIBERNATE_DIALECT' 'org.hibernate.dialect.PostgreSQLDialect'
    Set-RunEnvironment 'SPRING_FLYWAY_ENABLED' 'true'
}

function Invoke-Maven([string]$Stage, [string[]]$Arguments, [switch]$Tests) {
    Write-Output "START $Stage"
    $log = Join-Path $OutputRoot ($Stage + '.log')
    & $Maven @Arguments *> $log
    if ($LASTEXITCODE -ne 0) { throw "Maven failed: $Stage; local diagnostics retained." }
    Select-String -LiteralPath $log -Pattern '^\[INFO\] BUILD ', '^\[INFO\] Total time:' |
        ForEach-Object { Write-Output $_.Line }
    if (Select-String -LiteralPath $log -Pattern 'GenerationTarget encountered exception|Error executing DDL|Schema-validation:') {
        throw 'Schema/DDL error marker detected.'
    }
    if ($Tests) {
        $reports = Join-Path $projectRoot 'target\surefire-reports'
        $total = 0; $failures = 0; $errors = 0; $skipped = 0; $tagged = 0
        $suites = @(Get-ChildItem -LiteralPath $reports -Filter 'TEST-*.xml')
        foreach ($report in $suites) {
            [xml]$xml = Get-Content -LiteralPath $report.FullName -Raw
            $total += [int]$xml.testsuite.tests
            $failures += [int]$xml.testsuite.failures
            $errors += [int]$xml.testsuite.errors
            $skipped += [int]$xml.testsuite.skipped
            if ($xml.testsuite.name -match '(EventConcurrencyIntegrationTest|EventAnniversaryConcurrencyTest|NotificationConcurrencyTest|EventMediaConcurrencyTest)$') {
                $tagged += [int]$xml.testsuite.tests
            }
        }
        if ($total -eq 0 -or ($failures + $errors + $skipped) -ne 0) { throw 'Incomplete/failing test reports.' }
        if ($Stage -eq 'pg-full' -and $tagged -eq 0) { throw 'PostgreSQL concurrency suite absent.' }
        if ($Stage -eq 'h2-fast' -and $tagged -ne 0) { throw 'Unexpected tagged H2 selection.' }
        $row = [pscustomobject]@{ Stage = $Stage; Tests = $total; Suites = $suites.Count;
            Failures = $failures; Errors = $errors; Skipped = $skipped; TaggedCases = $tagged }
        $results.Add($row)
        Write-Output ($row | ConvertTo-Json -Compress)
        Copy-Item -LiteralPath $reports -Destination (Join-Path $OutputRoot ($Stage + '-reports')) -Recurse
    }
}

foreach ($testPort in @($port, 19036, 19037)) {
    if (Get-NetTCPConnection -LocalPort $testPort -State Listen -ErrorAction SilentlyContinue) {
        throw "Port $testPort is in use; no existing server will be stopped."
    }
}
$version = ((Invoke-Pg 'postgres' @('--version')) -join '').Trim()
if ($version -notmatch '^postgres \(PostgreSQL\) 16\.') { throw 'PostgreSQL 16 binaries required.' }
New-Item -Path $OutputRoot -ItemType Directory | Out-Null
Push-Location $projectRoot
try {
    foreach ($file in $protected) { $hashes[$file] = (Get-FileHash -LiteralPath $file).Hash }
    Set-RunEnvironment 'JAVA_HOME' $JavaHome
    Set-RunEnvironment 'SPRING_CONFIG_LOCATION' 'classpath:/application.yml'
    Set-RunEnvironment 'SPRING_CONFIG_ADDITIONAL_LOCATION' $null
    Set-RunEnvironment 'SPRING_APPLICATION_JSON' $null
    Set-RunEnvironment 'JAVA_TOOL_OPTIONS' $null
    Set-RunEnvironment 'JDK_JAVA_OPTIONS' $null
    Set-RunEnvironment 'JWT_SECRET' (New-RunSecret)
    Set-RunEnvironment 'OTP_PEPPER' (New-RunSecret)
    Set-RunEnvironment 'MAIL_HOST' '127.0.0.1'
    foreach ($name in @([Environment]::GetEnvironmentVariables('Process').Keys | Where-Object { $_ -like 'APP_STORAGE_S3_*' })) {
        Set-RunEnvironment $name $null
    }
    foreach ($name in @('TWILIO_ACCOUNT_SID', 'TWILIO_AUTH_TOKEN', 'TWILIO_VERIFY_SERVICE_SID',
            'GOONG_REST_API_KEY', 'STORAGE_ACCESS_KEY_ID', 'STORAGE_SECRET_ACCESS_KEY', 'STORAGE_S3_ENDPOINT',
            'STORAGE_S3_PRESIGNER_ENDPOINT', 'STORAGE_PUBLIC_BASE_URL')) {
        Set-RunEnvironment $name $null
    }
    Set-RunEnvironment 'STORAGE_PRIVATE_BUCKET_CONFIRMED' 'false'
    $common = @('-Duser.timezone=UTC', '-Dapp.event-reminders.enabled=false',
        '-Dspring.jpa.properties.hibernate.hbm2ddl.halt_on_error=true', '-Dgroups=', '-DexcludedGroups=',
        '-DskipTests=false', '-Dmaven.test.skip=false')
    if (-not $HttpOnly -and -not $SkipH2) {
        Set-RunEnvironment 'SPRING_PROFILES_ACTIVE' 'default'
        Set-RunEnvironment 'SPRING_DATASOURCE_URL' ('jdbc:h2:mem:media02_' + $prefix + ';MODE=PostgreSQL;DB_CLOSE_DELAY=-1')
        Set-RunEnvironment 'SPRING_DATASOURCE_USERNAME' 'sa'
        Set-RunEnvironment 'SPRING_DATASOURCE_PASSWORD' $null
        Set-RunEnvironment 'SPRING_DATASOURCE_DRIVER_CLASS_NAME' 'org.h2.Driver'
        Set-RunEnvironment 'SPRING_JPA_HIBERNATE_DDL_AUTO' 'update'
        Set-RunEnvironment 'SPRING_JPA_PROPERTIES_HIBERNATE_DIALECT' 'org.hibernate.dialect.H2Dialect'
        Set-RunEnvironment 'SPRING_FLYWAY_ENABLED' 'false'
        $fast = @($common | Where-Object { $_ -notlike '-DexcludedGroups=*' }) +
            @('-DexcludedGroups=postgres-concurrency', '-Dspring.datasource.password=')
        Invoke-Maven 'h2-fast' (@('clean', 'install') + $fast) -Tests
    } else {
        $results.Add([pscustomobject]@{ Stage = 'h2-fast'; Result = 'NOT RUN by explicit selection' })
        Invoke-Maven 'compile-http' @('test-compile', '-DskipTests', '-Duser.timezone=UTC')
    }
    Invoke-Pg 'initdb' @('-D', $data, '-U', $user, '-A', 'trust', '--encoding=UTF8', '--locale=C') |
        Out-File -LiteralPath (Join-Path $OutputRoot 'initdb.log') -Encoding utf8
    $clusterOwned = $true
    $startup = Start-Process -FilePath (Join-Path $PgBin 'pg_ctl.exe') -WindowStyle Hidden -PassThru `
        -ArgumentList @('-D', ('"' + $data + '"'), '-l', ('"' + (Join-Path $OutputRoot 'postgres.log') + '"'),
            '-o', ('"-h 127.0.0.1 -p ' + $port + '"'), '-w', 'start') `
        -RedirectStandardOutput (Join-Path $OutputRoot 'startup.log') `
        -RedirectStandardError (Join-Path $OutputRoot 'startup-error.log')
    $startup.WaitForExit()
    if ($startup.ExitCode -ne 0) { throw 'Owned PostgreSQL startup failed.' }
    foreach ($db in @($httpDb, $fullDb)) {
        Invoke-Pg 'createdb' @('-h', '127.0.0.1', '-p', "$port", '-U', $user, $db) | Out-Null
    }
    if (-not $HttpOnly) {
        Use-Postgres $fullDb
        Invoke-Maven 'pg-full' (@('clean', 'install') + $common) -Tests
    }
    Use-Postgres $httpDb
    $access = 'vlmedia' + [guid]::NewGuid().ToString('N')
    $secret = New-RunSecret
    Set-RunEnvironment 'MINIO_ROOT_USER' $access
    Set-RunEnvironment 'MINIO_ROOT_PASSWORD' $secret
    Set-RunEnvironment 'MINIO_API_CORS_ALLOW_ORIGIN' 'http://127.0.0.1:5173'
    Set-RunEnvironment 'MINIO_BROWSER' 'off'
    Set-RunEnvironment 'MINIO_UPDATE' 'off'
    Set-RunEnvironment 'MINIO_CALLHOME_ENABLE' 'off'
    Set-RunEnvironment 'STORAGE_ACCESS_KEY_ID' $access
    Set-RunEnvironment 'STORAGE_SECRET_ACCESS_KEY' $secret
    Set-RunEnvironment 'APP_STORAGE_S3_ACCESS_KEY_ID' $access
    Set-RunEnvironment 'APP_STORAGE_S3_SECRET_ACCESS_KEY' $secret
    Set-RunEnvironment 'STORAGE_S3_ENDPOINT' 'http://127.0.0.1:19036'
    Set-RunEnvironment 'STORAGE_S3_PRESIGNER_ENDPOINT' 'http://127.0.0.1:19036'
    Set-RunEnvironment 'STORAGE_S3_REGION' 'us-east-1'
    Set-RunEnvironment 'STORAGE_S3_PATH_STYLE' 'true'
    Set-RunEnvironment 'STORAGE_S3_BUCKET' 'vl-media02-public'
    Set-RunEnvironment 'STORAGE_PRIVATE_BUCKET' 'vl-media02-private'
    Set-RunEnvironment 'EVENT_MEDIA_STORAGE_E2E' 'true'
    New-Item -ItemType Directory -Path $minioData | Out-Null
    $minio = Start-Process -FilePath $MinioExe -WindowStyle Hidden -PassThru `
        -ArgumentList @('server', ('"' + $minioData + '"'), '--address', '127.0.0.1:19036',
            '--console-address', '127.0.0.1:19037', '--quiet') `
        -RedirectStandardOutput (Join-Path $OutputRoot 'minio.log') `
        -RedirectStandardError (Join-Path $OutputRoot 'minio-error.log')
    $deadline = [DateTime]::UtcNow.AddSeconds(60)
    do {
        if ($minio.HasExited) { throw 'Owned MinIO exited; inspect local log.' }
        $health = curl.exe -s --noproxy '*' --max-time 2 -o NUL -w '%{http_code}' 'http://127.0.0.1:19036/minio/health/ready'
        if ($health -eq '200') { break }
        Start-Sleep -Milliseconds 200
    } while ([DateTime]::UtcNow -lt $deadline)
    if ($health -ne '200') { throw 'MinIO readiness timeout.' }
    $listeners = @(Get-NetTCPConnection -LocalPort 19036 -State Listen -ErrorAction Stop)
    if ($listeners.Count -eq 0 -or -not ($listeners.LocalAddress -contains '127.0.0.1')) {
        throw 'MinIO listener does not belong to the owned loopback process.'
    }
    foreach ($listener in $listeners) {
        if ($listener.OwningProcess -ne $minio.Id -or -not [Net.IPAddress]::IsLoopback([Net.IPAddress]::Parse($listener.LocalAddress))) {
            throw 'MinIO listener does not belong to the owned loopback process.'
        }
    }
    Write-Output "OWNED MINIO PID=$($minio.Id); verified loopback listeners=$($listeners.Count)"
    & $MinioExe --version *> (Join-Path $OutputRoot 'minio-version.txt')
    Write-Output "RUNTIME $version; owned MinIO loopback19036; private/public test buckets only"
    $classpathFile = Join-Path $OutputRoot 'test-classpath.txt'
    Invoke-Maven 'classpath' @('dependency:build-classpath', '-Dmdep.includeScope=test', "-Dmdep.outputFile=$classpathFile")
    $classpath = 'target/test-classes;target/classes;' + (Get-Content -LiteralPath $classpathFile -Raw).Trim()
    Write-Output 'START storage-http'
    $httpLog = Join-Path $OutputRoot 'storage-http.log'
    & $java '-Duser.timezone=UTC' '-cp' $classpath 'com.company.project.module.event.EventMediaStorageHttpVerification' *> $httpLog
    if ($LASTEXITCODE -ne 0) { throw 'Real-storage HTTP verification failed; inspect local sanitized diagnostics.' }
    $summary = @(Select-String -LiteralPath $httpLog -Pattern '^MEDIA STORAGE E2E SUMMARY: PASS=\d+ FAIL=0 BLOCKED=0 requests=\d+$')
    if ($summary.Count -ne 1) { throw 'Missing real-storage HTTP summary.' }
    Select-String -LiteralPath $httpLog -Pattern '^PROVISION ', '^MEDIA runtime:', '^LOGIN ', '^MEDIA STORAGE E2E SUMMARY:' |
        ForEach-Object { Write-Output $_.Line }
    $results.Add([pscustomobject]@{ Stage = 'storage-http'; Summary = $summary[0].Line })
    $results | ConvertTo-Json | Out-File -LiteralPath (Join-Path $OutputRoot 'results.json') -Encoding utf8
    Write-Output "MEDIA02 GATE PASS; evidence: $OutputRoot"
} finally {
    try {
        try {
            if ($null -ne $minio -and -not $minio.HasExited) {
                Stop-Process -Id $minio.Id
                $minio.WaitForExit()
                Write-Output 'OWNED MINIO STOPPED'
            }
        } finally {
            if ($clusterOwned) {
                & (Join-Path $PgBin 'pg_ctl.exe') '-D' $data '-m' 'fast' '-w' 'stop' *> (Join-Path $OutputRoot 'shutdown.log')
                if ($LASTEXITCODE -ne 0) { Write-Warning 'Check owned PostgreSQL shutdown.log.' }
            }
        }
    } finally {
        foreach ($name in $environment.Keys) {
            if ($null -eq $environment[$name]) {
                Remove-Item -LiteralPath ('Env:' + $name) -ErrorAction SilentlyContinue
            } else {
                [Environment]::SetEnvironmentVariable($name, $environment[$name], 'Process')
            }
        }
        foreach ($file in $protected) {
            if ((Get-FileHash -LiteralPath $file).Hash -ne $hashes[$file]) {
                Write-Warning "Protected file changed: $file"
            }
        }
        Pop-Location
    }
}
