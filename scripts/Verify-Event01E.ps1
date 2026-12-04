param(
    [Parameter(Mandatory = $true)][string]$PgBin,
    [Parameter(Mandatory = $true)][string]$JavaHome,
    [string]$Maven = 'mvn.cmd',
    [string]$OutputRoot = (Join-Path $env:TEMP ('vietlineage-event01e1-' + [guid]::NewGuid().ToString('N')))
)

$ErrorActionPreference = 'Stop'
$projectRoot = Split-Path -Parent $PSScriptRoot
$OutputRoot = [IO.Path]::GetFullPath($OutputRoot)
$temporaryRoot = [IO.Path]::GetFullPath($env:TEMP).TrimEnd('\') + '\'
if (-not $OutputRoot.StartsWith($temporaryRoot, [StringComparison]::OrdinalIgnoreCase)) {
    throw 'OutputRoot must stay inside the temporary directory.'
}
$PgBin = (Resolve-Path -LiteralPath $PgBin).Path
$JavaHome = (Resolve-Path -LiteralPath $JavaHome).Path
$Maven = (Get-Command $Maven -ErrorAction Stop).Source
$java = Join-Path $JavaHome 'bin\java.exe'
$port = 15436
$dbUser = 'vl_event_test'
$suffix = [guid]::NewGuid().ToString('N')
$focusedDb = 'genealogy_event01b_event01e_' + $suffix
$fullDb = $focusedDb + '_full'
$restoreDb = $focusedDb + '_restore'
$legacyDb = $focusedDb + '_legacy'
$data = Join-Path $OutputRoot 'data'
$script:results = [System.Collections.Generic.List[object]]::new()
$environment = @{}
$clusterOwned = $false
$protectedFiles = @('pom.xml', 'src/main/resources/application.yml',
    'src/main/resources/application-postgres.yml', 'src/main/resources/db/migration/V1__baseline.sql')
$beforeHashes = @{}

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
    $generator = [Security.Cryptography.RandomNumberGenerator]::Create()
    try { $generator.GetBytes($bytes) } finally { $generator.Dispose() }
    return [Convert]::ToBase64String($bytes)
}

function Invoke-Pg([string]$Tool, [string[]]$Arguments) {
    $output = & (Join-Path $PgBin ($Tool + '.exe')) @Arguments 2>&1
    if ($LASTEXITCODE -ne 0) {
        $output | Out-File -LiteralPath (Join-Path $OutputRoot ($Tool + '-error.log')) -Encoding utf8
        throw "PostgreSQL tool failed: $Tool; diagnostics retained locally."
    }
    return $output
}

function Read-Pg([string]$Database, [string]$Sql) {
    return ((Invoke-Pg 'psql' @('-X', '-h', '127.0.0.1', '-p', "$port", '-U', $dbUser,
        '-d', $Database, '-A', '-t', '-v', 'ON_ERROR_STOP=1', '-c', $Sql)) -join "`n").Trim()
}

function Use-Postgres([string]$Database) {
    Set-RunEnvironment 'DB_URL' "jdbc:postgresql://127.0.0.1:$port/$Database"
    Set-RunEnvironment 'DB_USER' $dbUser
    Set-RunEnvironment 'DB_PASS' (New-RunSecret)
    Set-RunEnvironment 'SPRING_PROFILES_ACTIVE' 'postgres'
    Set-RunEnvironment 'SPRING_DATASOURCE_URL' $env:DB_URL
    Set-RunEnvironment 'SPRING_DATASOURCE_USERNAME' $dbUser
    Set-RunEnvironment 'SPRING_DATASOURCE_PASSWORD' $env:DB_PASS
    Set-RunEnvironment 'SPRING_DATASOURCE_DRIVER_CLASS_NAME' 'org.postgresql.Driver'
    Set-RunEnvironment 'SPRING_JPA_HIBERNATE_DDL_AUTO' 'validate'
    Set-RunEnvironment 'SPRING_JPA_PROPERTIES_HIBERNATE_DIALECT' 'org.hibernate.dialect.PostgreSQLDialect'
    Set-RunEnvironment 'SPRING_FLYWAY_ENABLED' 'true'
}

function Record-Tests([string]$Stage) {
    $reports = Join-Path $projectRoot 'target\surefire-reports'
    $suites = @(Get-ChildItem -LiteralPath $reports -Filter 'TEST-*.xml')
    $total = 0; $failures = 0; $errors = 0; $skipped = 0; $races = 0; $anniversaryRaces = 0; $reminderRaces = 0; $mediaRaces = 0
    foreach ($file in $suites) {
        [xml]$xml = Get-Content -LiteralPath $file.FullName -Raw
        $total += [int]$xml.testsuite.tests
        $failures += [int]$xml.testsuite.failures
        $errors += [int]$xml.testsuite.errors
        $skipped += [int]$xml.testsuite.skipped
        if ($xml.testsuite.name -eq 'com.company.project.module.event.controller.EventConcurrencyIntegrationTest') {
            $races += [int]$xml.testsuite.tests
        }
        if ($xml.testsuite.name -eq 'com.company.project.module.event.controller.EventAnniversaryConcurrencyTest') {
            $anniversaryRaces += [int]$xml.testsuite.tests
        }
        if ($xml.testsuite.name -eq 'com.company.project.module.notification.controller.NotificationConcurrencyTest') {
            $reminderRaces += [int]$xml.testsuite.tests
        }
        if ($xml.testsuite.name -eq 'com.company.project.module.event.EventMediaConcurrencyTest') {
            $mediaRaces += [int]$xml.testsuite.tests
        }
    }
    if ($total -eq 0 -or ($failures + $errors + $skipped) -ne 0) {
        throw "Incomplete or failing Surefire results: $Stage"
    }
    if ($Stage -in @('pg-focused', 'pg-full') -and ($races -eq 0 -or $anniversaryRaces -eq 0 -or $reminderRaces -eq 0 -or $mediaRaces -eq 0)) {
        throw "PostgreSQL concurrency suite was not executed: $Stage"
    }
    if ($Stage -eq 'h2-fast' -and ($races + $anniversaryRaces + $reminderRaces + $mediaRaces) -ne 0) {
        throw 'H2 fast selection unexpectedly included the PostgreSQL concurrency tag.'
    }
    $row = [pscustomobject]@{ Stage = $Stage; Suites = $suites.Count; Tests = $total;
        Failures = $failures; Errors = $errors; Skipped = $skipped; EventConcurrencyCases = $races;
        AnniversaryConcurrencyCases = $anniversaryRaces; ReminderConcurrencyCases = $reminderRaces; MediaConcurrencyCases = $mediaRaces }
    $script:results.Add($row)
    Write-Output ($row | ConvertTo-Json -Compress)
    Copy-Item -LiteralPath $reports -Destination (Join-Path $OutputRoot ($Stage + '-reports')) -Recurse
}

function Invoke-Maven([string]$Stage, [string[]]$Arguments, [switch]$Tests) {
    Write-Output "START $Stage"
    $log = Join-Path $OutputRoot ($Stage + '.log')
    & $Maven @Arguments *> $log
    $exitCode = $LASTEXITCODE
    Select-String -LiteralPath $log -Pattern '^\[INFO\] BUILD ', '^\[INFO\] Total time:' |
        ForEach-Object { Write-Output $_.Line }
    if ($exitCode -ne 0) { throw "Maven failed: $Stage; inspect its private local log." }
    if ($Tests) { Record-Tests $Stage }
}

if (Test-Path -LiteralPath $OutputRoot) { throw 'OutputRoot must be new; no existing cluster is reused.' }
if (-not (Test-Path -LiteralPath $java)) { throw 'Java executable not found.' }
$binaryVersion = ((Invoke-Pg 'postgres' @('--version')) -join '').Trim()
if ($binaryVersion -notmatch '^postgres \(PostgreSQL\) 16\.') { throw 'PostgreSQL 16 binaries are required.' }
if (Get-NetTCPConnection -LocalPort $port -State Listen -ErrorAction SilentlyContinue) {
    throw "Port $port is in use; no existing server will be stopped."
}
New-Item -Path $OutputRoot -ItemType Directory | Out-Null
Push-Location $projectRoot
try {
    foreach ($file in $protectedFiles) { $beforeHashes[$file] = (Get-FileHash -LiteralPath $file).Hash }
    foreach ($name in @('PGHOST', 'PGPORT', 'PGDATABASE', 'PGUSER', 'PGPASSWORD', 'PGOPTIONS',
            'PGSERVICE', 'PGSERVICEFILE', 'PGPASSFILE', 'SPRING_APPLICATION_JSON', 'SPRING_CONFIG_IMPORT',
            'TWILIO_ACCOUNT_SID', 'TWILIO_AUTH_TOKEN', 'TWILIO_VERIFY_SERVICE_SID', 'RESEND_API_KEY',
            'RESEND_FROM_EMAIL', 'GOOGLE_CLIENT_ID', 'GOONG_REST_API_KEY', 'STORAGE_ACCESS_KEY_ID',
            'STORAGE_SECRET_ACCESS_KEY', 'STORAGE_S3_ENDPOINT', 'STORAGE_S3_PRESIGNER_ENDPOINT',
            'STORAGE_PRIVATE_BUCKET', 'STORAGE_PUBLIC_BASE_URL')) {
        Set-RunEnvironment $name $null
    }
    Set-RunEnvironment 'JAVA_HOME' $JavaHome
    Set-RunEnvironment 'SPRING_CONFIG_LOCATION' 'classpath:/application.yml'
    Set-RunEnvironment 'JWT_SECRET' (New-RunSecret)
    Set-RunEnvironment 'OTP_PEPPER' (New-RunSecret)
    Set-RunEnvironment 'RESEND_API_KEY' $null
    Set-RunEnvironment 'STORAGE_PRIVATE_BUCKET_CONFIRMED' 'false'
    Set-RunEnvironment 'EVENT_HTTP_E2E' 'true'

    Invoke-Pg 'initdb' @('-D', $data, '-U', $dbUser, '-A', 'trust', '--encoding=UTF8', '--locale=C') |
        Out-File -LiteralPath (Join-Path $OutputRoot 'initdb.log') -Encoding utf8
    $clusterOwned = $true
    # pg_ctl's child must not inherit the PowerShell pipeline and hold its stdout open.
    $serverLog = Join-Path $OutputRoot 'postgres.log'
    $startup = Start-Process -FilePath (Join-Path $PgBin 'pg_ctl.exe') -WindowStyle Hidden -PassThru `
        -ArgumentList @('-D', ('"' + $data + '"'), '-l', ('"' + $serverLog + '"'),
            '-o', ('"-h 127.0.0.1 -p ' + $port + '"'), '-w', 'start') `
        -RedirectStandardOutput (Join-Path $OutputRoot 'startup.log') `
        -RedirectStandardError (Join-Path $OutputRoot 'startup-error.log')
    $startup.WaitForExit()
    if ($startup.ExitCode -ne 0) { throw 'Owned PostgreSQL startup failed; inspect startup logs.' }
    $actualVersion = Read-Pg 'postgres' 'show server_version'
    $majorNumber = [int](Read-Pg 'postgres' 'show server_version_num')
    if ($majorNumber -lt 160000 -or $majorNumber -ge 170000) { throw 'Runtime is not PostgreSQL 16.' }
    Write-Output "RUNTIME PostgreSQL $actualVersion; dedicated loopback port $port"
    foreach ($db in @($focusedDb, $fullDb, $restoreDb, $legacyDb)) {
        Invoke-Pg 'createdb' @('-h', '127.0.0.1', '-p', "$port", '-U', $dbUser, $db) | Out-Null
    }

    $common = @('-Duser.timezone=UTC', '-Dapp.event-reminders.enabled=false', '-Dspring.jpa.properties.hibernate.hbm2ddl.halt_on_error=true',
        '-Dgroups=', '-DexcludedGroups=', '-DskipTests=false', '-Dmaven.test.skip=false')
    Use-Postgres $legacyDb
    Invoke-Maven 'pg-legacy-upgrade' (@('clean', 'test', '-Dtest=EventPostgresUpgradeVerification') + $common) -Tests
    Use-Postgres $focusedDb
    Invoke-Maven 'pg-baseline' (@('clean', 'test', '-Dtest=EventPostgresBaselineVerification') + $common) -Tests
    $fingerprintSql = "select (select count(*) from events)||','||(select count(*) from donations)||','||" +
        "(select count(*) from notification_rules)||','||(select count(*) from event_media)||','||" +
        "(select count(*) from flyway_schema_history where success)||','||" +
        "(select count(*) from pg_constraint where conrelid='events'::regclass and conname like 'ck_events_%' and convalidated)||','||" +
        "(select count(*) from event_reminder_jobs)||','||" +
        "(select count(*) from pg_constraint where conrelid='event_reminder_jobs'::regclass and convalidated)||','||" +
        "(select count(*) from pg_constraint where conrelid='events'::regclass and conname='uk_events_occurrence_key' and convalidated)||','||" +
        "(select count(*) from event_media_uploads)||','||" +
        "(select count(*) from pg_constraint where conrelid='event_media_uploads'::regclass and contype<>'p' and convalidated)||','||" +
        "(select count(*) from pg_constraint where conrelid='event_media'::regclass and conname='uk_event_media_pair' and convalidated)"
    $fingerprint = Read-Pg $focusedDb $fingerprintSql
    $backup = Join-Path $OutputRoot 'synthetic-event-schema.dump'
    Invoke-Pg 'pg_dump' @('-h', '127.0.0.1', '-p', "$port", '-U', $dbUser,
        '-d', $focusedDb, '-Fc', '-f', $backup) | Out-Null
    Invoke-Pg 'pg_restore' @('-h', '127.0.0.1', '-p', "$port", '-U', $dbUser,
        '-d', $restoreDb, '--single-transaction', '--exit-on-error', $backup) | Out-Null
    if ((Read-Pg $restoreDb $fingerprintSql) -ne $fingerprint) { throw 'Synthetic backup/restore mismatch.' }
    Write-Output "SYNTHETIC BACKUP/RESTORE PASS: counts/checks/history $fingerprint"
    Read-Pg $restoreDb "select conname||':'||convalidated from pg_constraint where conrelid='events'::regclass or confrelid='events'::regclass order by conname" |
        Out-File -LiteralPath (Join-Path $OutputRoot 'event-constraints.txt') -Encoding utf8

    $selection = '-Dtest=Event*Test,Notification*Test,Location*Test,PrivateMediaObjectsTest,StorageServiceTest,MemberLifecycleIntegrationTest,MemberPrivacyIntegrationTest,Auth01UserPrivacyIntegrationTest,AuthSecurityIntegrationTest'
    Invoke-Maven 'pg-focused' (@('clean', 'test', $selection) + $common) -Tests
    $asia = @($common | Where-Object { $_ -notlike '-Duser.timezone=*' }) + '-Duser.timezone=Asia/Ho_Chi_Minh'
    Invoke-Maven 'pg-range-asia' (@('clean', 'test', '-Dtest=EventRangeIntegrationTest,EventLunarCalendarTest,EventAnniversaryCalculatorTest') + $asia) -Tests
    $classpathFile = Join-Path $OutputRoot 'test-classpath.txt'
    Invoke-Maven 'classpath' @('dependency:build-classpath', '-Dmdep.includeScope=test', "-Dmdep.outputFile=$classpathFile")
    $classpath = 'target/test-classes;target/classes;' + (Get-Content -LiteralPath $classpathFile -Raw).Trim()
    Write-Output 'START pg-http'
    $httpLog = Join-Path $OutputRoot 'pg-http.log'
    & $java '-Duser.timezone=UTC' '-cp' $classpath 'com.company.project.module.event.EventHttpE2EVerification' *> $httpLog
    if ($LASTEXITCODE -ne 0) { throw 'Standalone HTTP verification failed; inspect its private local log.' }
    $httpSummary = @(Select-String -LiteralPath $httpLog -Pattern '^HTTP E2E SUMMARY: PASS=\d+ FAIL=0 BLOCKED=0 requests=\d+$')
    if ($httpSummary.Count -ne 1) { throw 'Missing HTTP E2E summary.' }
    Select-String -LiteralPath $httpLog -Pattern '^HTTP runtime:', '^LOGIN ', '^HTTP E2E SUMMARY:' |
        ForEach-Object { Write-Output $_.Line }

    Set-RunEnvironment 'SPRING_PROFILES_ACTIVE' 'default'
    Set-RunEnvironment 'DB_URL' ('jdbc:h2:mem:event01e1_' + $suffix + ';MODE=PostgreSQL;DB_CLOSE_DELAY=-1')
    Set-RunEnvironment 'DB_USER' 'sa'
    Set-RunEnvironment 'SPRING_DATASOURCE_URL' $env:DB_URL
    Set-RunEnvironment 'SPRING_DATASOURCE_USERNAME' 'sa'
    Set-RunEnvironment 'SPRING_DATASOURCE_PASSWORD' $null
    Set-RunEnvironment 'SPRING_DATASOURCE_DRIVER_CLASS_NAME' 'org.h2.Driver'
    Set-RunEnvironment 'SPRING_JPA_HIBERNATE_DDL_AUTO' 'update'
    Set-RunEnvironment 'SPRING_JPA_PROPERTIES_HIBERNATE_DIALECT' 'org.hibernate.dialect.H2Dialect'
    Set-RunEnvironment 'SPRING_FLYWAY_ENABLED' 'false'
    $fast = @($common | Where-Object { $_ -notlike '-DexcludedGroups=*' }) +
        @('-DexcludedGroups=postgres-concurrency', '-Dspring.datasource.password=')
    Invoke-Maven 'h2-fast' (@('clean', 'install') + $fast) -Tests

    Use-Postgres $fullDb
    Invoke-Maven 'pg-baseline-full' (@('clean', 'test', '-Dtest=EventPostgresBaselineVerification') + $common) -Tests
    Invoke-Maven 'pg-full' (@('clean', 'install') + $common) -Tests
    $script:results | ConvertTo-Json | Out-File -LiteralPath (Join-Path $OutputRoot 'results.json') -Encoding utf8
    Write-Output "VERIFICATION GATE PASS; evidence: $OutputRoot"
} finally {
    try {
        if ($clusterOwned) {
            $shutdownLog = Join-Path $OutputRoot 'shutdown.log'
            & (Join-Path $PgBin 'pg_ctl.exe') '-D' $data '-m' 'fast' '-w' 'stop' *> $shutdownLog
            if ($LASTEXITCODE -ne 0) { Write-Warning 'Check shutdown.log for the owned test cluster.' }
        }
    } finally {
        foreach ($name in $environment.Keys) {
            if ($null -eq $environment[$name]) {
                Remove-Item -LiteralPath ('Env:' + $name) -ErrorAction SilentlyContinue
            } else {
                [Environment]::SetEnvironmentVariable($name, $environment[$name], 'Process')
            }
        }
        foreach ($file in $protectedFiles) {
            if ((Get-FileHash -LiteralPath $file).Hash -ne $beforeHashes[$file]) {
                Write-Warning "Protected file changed during verification: $file"
            }
        }
        Pop-Location
    }
}
