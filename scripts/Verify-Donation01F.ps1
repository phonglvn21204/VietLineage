param(
    [switch]$RunSyntheticDonationTests,
    [Parameter(Mandatory = $true)][string]$PgBin,
    [Parameter(Mandatory = $true)][string]$JavaHome,
    [string]$Maven = 'mvn.cmd',
    [string]$FocusedTests = '',
    [switch]$VerifyFreshBaseline,
    [switch]$VerifyWebsite,
    [switch]$VerifyReport,
    [switch]$VerifyReportTransport,
    [switch]$VerifyReportTwoNode,
    [switch]$VerifyReportRecovery,
    [switch]$VerifyWebsiteLoad,
    [switch]$WebsiteLoadOnly,
    [switch]$WebsiteMultiprocessOnly,
    [switch]$VerifySharingRecovery,
    [switch]$SharingRecoveryOnly,
    [switch]$ReportFoundationOnly,
    [switch]$VerifyDonationLoad,
    [switch]$DonationLoadOnly,
    [string]$DonationLoadFilter = '',
    [string]$OutputRoot = (Join-Path $env:TEMP ('vietlineage-donation01f-' + [guid]::NewGuid().ToString('N')))
)

$ErrorActionPreference = 'Stop'
if (-not $RunSyntheticDonationTests) { throw 'Explicit -RunSyntheticDonationTests opt-in required.' }
if ($DonationLoadOnly -and -not $VerifyDonationLoad) { throw 'DonationLoadOnly requires VerifyDonationLoad.' }
if ($WebsiteLoadOnly -and -not $VerifyWebsiteLoad) { throw 'WebsiteLoadOnly requires VerifyWebsiteLoad.' }
if ($WebsiteMultiprocessOnly -and -not $WebsiteLoadOnly) { throw 'WebsiteMultiprocessOnly requires explicit WebsiteLoadOnly diagnostic.' }
if ($SharingRecoveryOnly -and -not $VerifySharingRecovery) { throw 'SharingRecoveryOnly requires VerifySharingRecovery.' }
if ($SharingRecoveryOnly -and ($WebsiteLoadOnly -or $DonationLoadOnly)) { throw 'Select only one diagnostic-only mode.' }
if ($WebsiteLoadOnly -and $DonationLoadOnly) { throw 'Select only one diagnostic load-only mode.' }
if ($DonationLoadFilter -and (-not $VerifyDonationLoad -or $DonationLoadFilter -notmatch '^[A-Za-z0-9_]+$')) {
    throw 'DonationLoadFilter requires VerifyDonationLoad and a simple method name.'
}
if ($FocusedTests -and $FocusedTests -notmatch '^[A-Za-z0-9_,]+$') { throw 'FocusedTests must be simple test class names.' }
if ($ReportFoundationOnly -and (-not $FocusedTests -or $WebsiteLoadOnly -or $DonationLoadOnly -or $SharingRecoveryOnly)) {
    throw 'ReportFoundationOnly requires focused tests and no other diagnostic mode.'
}
if (($VerifyReport -or $VerifyReportTransport -or $VerifyReportTwoNode -or $VerifyReportRecovery) -and ($WebsiteLoadOnly -or $DonationLoadOnly -or $SharingRecoveryOnly)) {
    throw 'Report HTTP cannot be combined with other diagnostic-only modes.'
}
$projectRoot = Split-Path -Parent $PSScriptRoot
$OutputRoot = [IO.Path]::GetFullPath($OutputRoot)
$temporaryRoot = [IO.Path]::GetFullPath($env:TEMP).TrimEnd('\') + '\'
if (-not $OutputRoot.StartsWith($temporaryRoot, [StringComparison]::OrdinalIgnoreCase) -or
        (Split-Path -Leaf $OutputRoot) -notmatch '^vietlineage-donation01f-[a-zA-Z0-9_-]+$') {
    throw 'OutputRoot must be a named, owned directory inside TEMP.'
}
if (Test-Path -LiteralPath $OutputRoot) { throw 'OutputRoot must be new; existing data is never reused.' }
$PgBin = (Resolve-Path -LiteralPath $PgBin).Path
$JavaHome = (Resolve-Path -LiteralPath $JavaHome).Path
$Maven = (Get-Command $Maven -ErrorAction Stop).Source
$java = Join-Path $JavaHome 'bin\java.exe'
foreach ($tool in @('postgres', 'initdb', 'pg_ctl', 'createdb', 'psql', 'pg_dump', 'pg_restore')) {
    if (-not (Test-Path -LiteralPath (Join-Path $PgBin ($tool + '.exe')))) { throw 'Required PostgreSQL binary missing.' }
}
if (-not (Test-Path -LiteralPath $java)) { throw 'Java executable missing.' }
$binaryVersion = ((& (Join-Path $PgBin 'postgres.exe') --version) -join '').Trim()
if ($LASTEXITCODE -ne 0 -or $binaryVersion -notmatch '^postgres \(PostgreSQL\) 16\.') { throw 'PostgreSQL 16 binaries required.' }
$port = 15442
function Assert-TestPortFree {
    $probe = [Net.Sockets.TcpListener]::new([Net.IPAddress]::Loopback, $port)
    $probe.ExclusiveAddressUse = $true
    try { $probe.Start() } catch { throw 'Dedicated test port is occupied; no existing process will be stopped.' }
    finally { $probe.Stop() }
}
Assert-TestPortFree
$null = Get-Command curl.exe -ErrorAction Stop
$dbUser = 'vl_donation01f'
$suffix = [guid]::NewGuid().ToString('N')
$httpDb = 'donation01f_' + $suffix + '_http'
$fullDb = 'donation01f_' + $suffix + '_full'
$data = Join-Path $OutputRoot 'pgdata'
$snapshot = Join-Path $OutputRoot 'source'
$environment = @{}
$clusterOwned = $false
$results = [System.Collections.Generic.List[object]]::new()
$sourceHashes = @{}
$initialHead = (& git -C $projectRoot rev-parse HEAD).Trim()
$initialBranch = (& git -C $projectRoot branch --show-current).Trim()

function Set-RunEnvironment([string]$Name, [AllowNull()][object]$Value) {
    if (-not $environment.ContainsKey($Name)) { $environment[$Name] = [Environment]::GetEnvironmentVariable($Name, 'Process') }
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
    $log = Join-Path $OutputRoot ($Tool + '-runner.log')
    & (Join-Path $PgBin ($Tool + '.exe')) @Arguments *> $log
    if ($LASTEXITCODE -ne 0) { throw "Owned PostgreSQL tool failed: $Tool; private local log retained." }
}

function Read-Pg([string]$Database, [string]$Sql) {
    $value = & (Join-Path $PgBin 'psql.exe') -X --no-password -h 127.0.0.1 -p $port -U $dbUser `
        -d $Database -A -t -v ON_ERROR_STOP=1 -c $Sql 2> (Join-Path $OutputRoot 'psql-private-error.log')
    if ($LASTEXITCODE -ne 0) { throw 'Owned database query failed.' }
    return ($value -join "`n").Trim()
}

function Use-Postgres([string]$Database, [bool]$Fresh = $false) {
    Set-RunEnvironment 'DB_URL' "jdbc:postgresql://127.0.0.1:$port/$Database"
    Set-RunEnvironment 'DB_USER' $dbUser
    Set-RunEnvironment 'DB_PASS' ''
    # Current model upgrades immutable fresh V1 through its separately guarded incremental path.
    Set-RunEnvironment 'SPRING_PROFILES_ACTIVE' $(if ($Fresh) { 'postgres,postgres-fresh-upgrade' } else { 'postgres' })
    Set-RunEnvironment 'SPRING_DATASOURCE_URL' $env:DB_URL
    Set-RunEnvironment 'SPRING_DATASOURCE_USERNAME' $dbUser
    Set-RunEnvironment 'SPRING_DATASOURCE_PASSWORD' ''
    Set-RunEnvironment 'SPRING_DATASOURCE_DRIVER_CLASS_NAME' 'org.postgresql.Driver'
    Set-RunEnvironment 'SPRING_JPA_HIBERNATE_DDL_AUTO' 'validate'
    Set-RunEnvironment 'SPRING_JPA_PROPERTIES_HIBERNATE_DIALECT' 'org.hibernate.dialect.PostgreSQLDialect'
    Set-RunEnvironment 'SPRING_FLYWAY_ENABLED' 'true'
}

function Use-H2 {
    foreach ($name in @('DB_URL', 'DB_USER', 'DB_PASS', 'SPRING_PROFILES_ACTIVE', 'SPRING_DATASOURCE_URL',
            'SPRING_DATASOURCE_USERNAME', 'SPRING_DATASOURCE_PASSWORD', 'SPRING_DATASOURCE_DRIVER_CLASS_NAME',
            'SPRING_JPA_PROPERTIES_HIBERNATE_DIALECT', 'SPRING_JPA_HIBERNATE_DDL_AUTO', 'SPRING_FLYWAY_ENABLED')) {
        Set-RunEnvironment $name $null
    }
}

function Record-Tests([string]$Stage, [string]$Log) {
    $reports = Join-Path $snapshot 'target\surefire-reports'
    $suites = @(Get-ChildItem -LiteralPath $reports -Filter 'TEST-*.xml')
    $total = 0; $failures = 0; $errors = 0; $skipped = 0; $donation = 0
    foreach ($file in $suites) {
        [xml]$xml = Get-Content -LiteralPath $file.FullName -Raw
        $total += [int]$xml.testsuite.tests
        $failures += [int]$xml.testsuite.failures
        $errors += [int]$xml.testsuite.errors
        $skipped += [int]$xml.testsuite.skipped
        if ($xml.testsuite.name -like 'com.company.project.module.donation.*') { $donation += [int]$xml.testsuite.tests }
    }
    if ($total -eq 0 -or ($failures + $errors + $skipped) -ne 0) { throw "Failing/incomplete XML results: $Stage" }
    $taggedFiles = @(Get-ChildItem -LiteralPath (Join-Path $snapshot 'src\test\java') -Filter '*.java' -Recurse |
        Where-Object { Select-String -LiteralPath $_.FullName -Pattern '@Tag\("postgres-concurrency"\)' -Quiet })
    foreach ($tagged in $taggedFiles) {
        $taggedReport = @(Get-ChildItem -LiteralPath $reports -Filter ('TEST-*.' + $tagged.BaseName + '.xml'))
        if (($Stage -eq 'pg-full' -and $taggedReport.Count -ne 1) -or
                ($Stage -eq 'h2-fast' -and $taggedReport.Count -ne 0)) { throw "Unexpected tag selection: $Stage" }
    }
    $summaries = @(Select-String -LiteralPath $Log -Pattern '^\[INFO\] Tests run: (\d+), Failures: (\d+), Errors: (\d+), Skipped: (\d+)')
    if ($summaries.Count -eq 0 -or [int]$summaries[-1].Matches[0].Groups[1].Value -ne $total) { throw 'XML/log count mismatch.' }
    if (Select-String -LiteralPath $Log -Pattern 'GenerationTarget encountered exception|Error executing DDL|CommandAcceptanceException') {
        throw "DDL error marker found: $Stage"
    }
    $row = [pscustomobject]@{ Stage = $Stage; Suites = $suites.Count; Tests = $total; DonationTests = $donation;
        Failures = $failures; Errors = $errors; Skipped = $skipped; Build = 'SUCCESS' }
    $results.Add($row)
    Copy-Item -LiteralPath $reports -Destination (Join-Path $OutputRoot ($Stage + '-reports')) -Recurse
    Write-Output ($row | ConvertTo-Json -Compress)
}

function Invoke-Maven([string]$Stage, [string[]]$Arguments, [switch]$Tests) {
    Write-Output "START $Stage"
    $log = Join-Path $OutputRoot ($Stage + '.log')
    & $Maven @Arguments *> $log
    $code = $LASTEXITCODE
    Select-String -LiteralPath $log -Pattern '^\[INFO\] BUILD ', '^\[INFO\] Total time:' | ForEach-Object { Write-Output $_.Line }
    if ($code -ne 0) { throw "Maven failed: $Stage; private local log retained." }
    if ($Tests) { Record-Tests $Stage $log }
}

function TestCase-Keys([string]$Stage) {
    $keys = [Collections.Generic.HashSet[string]]::new()
    foreach ($file in Get-ChildItem -LiteralPath (Join-Path $OutputRoot ($Stage + '-reports')) -Filter 'TEST-*.xml') {
        [xml]$xml = Get-Content -LiteralPath $file.FullName -Raw
        foreach ($case in $xml.testsuite.testcase) { $null = $keys.Add($case.classname + '::' + $case.name) }
    }
    return ,$keys
}

New-Item -Path $OutputRoot -ItemType Directory | Out-Null
# The synthetic DB dump still contains fake identities and auth hashes. Restrict artifact access.
$acl = Get-Acl -LiteralPath $OutputRoot
$acl.SetAccessRuleProtection($true, $false)
$identity = [Security.Principal.WindowsIdentity]::GetCurrent().Name
$rule = [Security.AccessControl.FileSystemAccessRule]::new($identity, 'FullControl', 'ContainerInherit,ObjectInherit', 'None', 'Allow')
$acl.AddAccessRule($rule)
Set-Acl -LiteralPath $OutputRoot -AclObject $acl
New-Item -Path $snapshot -ItemType Directory | Out-Null
Copy-Item -LiteralPath (Join-Path $projectRoot 'pom.xml') -Destination $snapshot
Copy-Item -LiteralPath (Join-Path $projectRoot 'src') -Destination $snapshot -Recurse
foreach ($file in @(Get-Item -LiteralPath (Join-Path $projectRoot 'pom.xml')) + @(Get-ChildItem -LiteralPath (Join-Path $projectRoot 'src') -File -Recurse)) {
    $relative = $file.FullName.Substring($projectRoot.Length + 1)
    $sourceHashes[$relative] = (Get-FileHash -LiteralPath $file.FullName).Hash
    if ((Get-FileHash -LiteralPath (Join-Path $snapshot $relative)).Hash -ne $sourceHashes[$relative]) { throw 'Snapshot byte mismatch.' }
}
Push-Location $snapshot
try {
    foreach ($entry in Get-ChildItem Env: | Where-Object { $_.Name -match '^(SPRING_|DB_|MAIL_|TWILIO_|GOONG_|STORAGE_|JWT_|OTP_|GOOGLE_|PG|WEBSITE_|SHARING_|REPORT_|DONATION_|EVENT_|MINIO_|AWS_|S3_|R2_)' -or
            $_.Name -in @('JAVA_TOOL_OPTIONS', 'JDK_JAVA_OPTIONS', 'MAVEN_OPTS', 'MAVEN_ARGS') }) {
        Set-RunEnvironment $entry.Name $null
    }
    Set-RunEnvironment 'JAVA_HOME' $JavaHome
    Set-RunEnvironment 'PATH' ((Join-Path $JavaHome 'bin') + ';' + $env:PATH)
    Set-RunEnvironment 'SPRING_CONFIG_LOCATION' 'classpath:/application.yml'
    Set-RunEnvironment 'JWT_SECRET' (New-RunSecret)
    Set-RunEnvironment 'OTP_PEPPER' (New-RunSecret)
    Set-RunEnvironment 'MAIL_HOST' '127.0.0.1'
    Set-RunEnvironment 'STORAGE_PRIVATE_BUCKET_CONFIRMED' 'false'
    Set-RunEnvironment 'DONATION_HTTP_E2E' 'true'
    Set-RunEnvironment 'WEBSITE_HTTP_E2E' $(if ($VerifyWebsite) { 'true' } else { $null })
    Set-RunEnvironment 'REPORT_HTTP_E2E' $(if ($VerifyReport -or $VerifyReportTransport -or $VerifyReportTwoNode -or $VerifyReportRecovery) { 'true' } else { $null })
    Set-RunEnvironment 'REPORT_TRANSPORT_E2E' $(if ($VerifyReportTransport) { 'true' } else { $null })
    Set-RunEnvironment 'REPORT_TWO_NODE_E2E' $(if ($VerifyReportTwoNode) { 'true' } else { $null })
    Set-RunEnvironment 'REPORT_RECOVERY_E2E' $(if ($VerifyReportRecovery) { 'true' } else { $null })
    Set-RunEnvironment 'DONATION01F_OUTPUT' $OutputRoot
    Set-RunEnvironment 'DONATION01F_PG_BIN' $PgBin
    if ($VerifyFreshBaseline) { Set-RunEnvironment 'DB_BASELINE_VERIFY' 'true' }
    Invoke-Pg 'initdb' @('-D', $data, '-U', $dbUser, '-A', 'trust', '--encoding=UTF8', '--locale=C')
    $clusterOwned = $true
    # Wait for pg_ctl itself, not PowerShell's native-command descendant process tree.
    $startup = Start-Process -FilePath (Join-Path $PgBin 'pg_ctl.exe') -WindowStyle Hidden -PassThru `
        -ArgumentList @('-D', ('"' + $data + '"'), '-l', ('"' + (Join-Path $OutputRoot 'postgres.log') + '"'),
            '-o', '"-h 127.0.0.1 -p 15442"', '-w', 'start') `
        -RedirectStandardOutput (Join-Path $OutputRoot 'pg-startup.log') `
        -RedirectStandardError (Join-Path $OutputRoot 'pg-startup-error.log')
    if (-not $startup.WaitForExit(60000) -or $startup.ExitCode -ne 0) { throw 'Owned PostgreSQL startup failed.' }
    $pidLines = Get-Content -LiteralPath (Join-Path $data 'postmaster.pid')
    if ([IO.Path]::GetFullPath($pidLines[1]) -ne [IO.Path]::GetFullPath($data)) { throw 'Postmaster ownership mismatch.' }
    $serverNumber = [int](Read-Pg 'postgres' 'show server_version_num')
    if ($serverNumber -lt 160000 -or $serverNumber -ge 170000) { throw 'Runtime is not PostgreSQL 16.' }
    $version = Read-Pg 'postgres' 'show server_version'
    Write-Output "RUNTIME PostgreSQL $version; new native cluster loopback $port; trust-auth test role only"
    Invoke-Pg 'createdb' @('--no-password', '-h', '127.0.0.1', '-p', "$port", '-U', $dbUser, $httpDb)
    Invoke-Pg 'createdb' @('--no-password', '-h', '127.0.0.1', '-p', "$port", '-U', $dbUser, $fullDb)
    $common = @('-B', '-ntp', '-Duser.timezone=UTC', '-Dapp.event-reminders.enabled=false',
        '-Dspring.test.context.cache.maxSize=8', '-Dspring.datasource.hikari.minimum-idle=0',
        '-Dspring.jpa.properties.hibernate.hbm2ddl.halt_on_error=true', '-Dlogging.level.root=WARN',
        '-Dlogging.level.com.company.project=WARN',
        '-Dlogging.level.org.springframework.boot.autoconfigure.security.servlet.UserDetailsServiceAutoConfiguration=OFF',
        '-DskipTests=false', '-Dmaven.test.skip=false', '-Dgroups=', '-DexcludedGroups=')
    if ($FocusedTests) {
        $focusedDb = 'donation01f_' + $suffix + '_focused'
        Invoke-Pg 'createdb' @('--no-password', '-h', '127.0.0.1', '-p', "$port", '-U', $dbUser, $focusedDb)
        Use-H2
        Invoke-Maven 'h2-focused' (@('clean', 'test', "-Dtest=$FocusedTests") + @($common | Where-Object { $_ -ne '-DexcludedGroups=' }) + '-DexcludedGroups=postgres-concurrency') -Tests
        Use-Postgres $focusedDb $VerifyFreshBaseline.IsPresent
        Invoke-Maven 'pg-focused' (@('clean', 'test', "-Dtest=$FocusedTests") + $common) -Tests
    }
    $httpSummary = $null
    $baselineSummary = $null
    if (-not ($DonationLoadOnly -or $WebsiteLoadOnly -or $SharingRecoveryOnly -or $ReportFoundationOnly)) {
    Use-Postgres $httpDb
    Invoke-Maven 'http-compile' (@('clean', 'test-compile', '-DskipTests=true') + @($common | Where-Object { $_ -ne '-DskipTests=false' }))
    $classpathFile = Join-Path $OutputRoot 'test-classpath.txt'
    Invoke-Maven 'classpath' @('-B', '-ntp', 'dependency:build-classpath', '-Dmdep.includeScope=test', "-Dmdep.outputFile=$classpathFile")
    $classpath = (Join-Path $snapshot 'target\test-classes') + ';' + (Join-Path $snapshot 'target\classes') + ';' +
        (Get-Content -LiteralPath $classpathFile -Raw).Trim()
    $baselineSummary = $null
    if ($VerifyFreshBaseline) {
        $referenceDb = 'donation01f_' + $suffix + '_reference'
        Invoke-Pg 'createdb' @('--no-password', '-h', '127.0.0.1', '-p', "$port", '-U', $dbUser, $referenceDb)
        Use-Postgres $referenceDb
        $baselineLog = Join-Path $OutputRoot 'baseline-native.log'
        & $java '-Duser.timezone=UTC' -cp $classpath 'com.company.project.module.donation.FreshBaselineVerification' *> $baselineLog
        $baselineExit = $LASTEXITCODE
        Select-String -LiteralPath $baselineLog -Pattern '^BASELINE ' | ForEach-Object { Write-Output $_.Line }
        if ($baselineExit -ne 0) { throw 'Fresh baseline schema/safety gate failed; private local diagnostics retained.' }
        $baselineSummary = Get-Content -LiteralPath (Join-Path $OutputRoot 'baseline-summary.json') -Raw | ConvertFrom-Json
        Use-Postgres $httpDb $true
    }
    $httpLog = Join-Path $OutputRoot 'http-e2e.log'
    & $java '-Duser.timezone=UTC' '-Dspring.jpa.properties.hibernate.hbm2ddl.halt_on_error=true' -cp $classpath `
        'com.company.project.module.donation.DonationHttpE2EVerification' *> $httpLog
    $httpExit = $LASTEXITCODE
    Select-String -LiteralPath $httpLog -Pattern '^LOGIN ', '^DONATION HTTP runtime:', '^DONATION HTTP SUMMARY ', '^BACKUP ', '^RESTORE SQL ', '^PROVIDERS ' |
        ForEach-Object { Write-Output $_.Line }
    if ($httpExit -ne 0) { throw 'Standalone HTTP/restore failed; sanitized diagnostics are in the local log.' }
    $httpSummary = Get-Content -LiteralPath (Join-Path $OutputRoot 'http-summary.json') -Raw | ConvertFrom-Json
    if ($httpSummary.httpCases -le 0 -or $httpSummary.restoreHttpCases -le 0 -or $httpSummary.failures -ne 0) { throw 'Missing HTTP summary.' }
    $websiteSummary = $null
    if ($VerifyWebsite) {
        $websiteSummary = Get-Content -LiteralPath (Join-Path $OutputRoot 'website-summary.json') -Raw | ConvertFrom-Json
        $websiteSql = Get-Content -LiteralPath (Join-Path $OutputRoot 'website-constraint-summary.json') -Raw | ConvertFrom-Json
        if ($websiteSummary.routesCovered -ne 22 -or $websiteSummary.httpCases -le 0 -or $websiteSummary.restoreHttpCases -le 0 -or
                $websiteSummary.defaultPolicyCases -le 0 -or $websiteSummary.failures -ne 0 -or $websiteSummary.blocked -ne 0 -or
                $websiteSql.nativeConstraintProbes -ne 4 -or $websiteSql.failures -ne 0) { throw 'Website gates incomplete.' }
        Select-String -LiteralPath $httpLog -Pattern '^WEBSITE ' | ForEach-Object { Write-Output $_.Line }
    }
    Use-H2
    Invoke-Maven 'h2-fast' (@('clean', 'install') + @($common | Where-Object { $_ -ne '-DexcludedGroups=' }) + '-DexcludedGroups=postgres-concurrency') -Tests
    if ($VerifyFreshBaseline) {
        Use-Postgres $fullDb
        Set-RunEnvironment 'DB_BASELINE_VERIFY' $null
        Invoke-Maven 'pg-legacy-full' (@('clean', 'install') + $common) -Tests
        $freshDb = 'donation01f_' + $suffix + '_fresh_full'
        Invoke-Pg 'createdb' @('--no-password', '-h', '127.0.0.1', '-p', "$port", '-U', $dbUser, $freshDb)
        Set-RunEnvironment 'DB_BASELINE_VERIFY' 'true'
        Use-Postgres $freshDb $true
    } else {
        Use-Postgres $fullDb
    }
    Invoke-Maven 'pg-full' (@('clean', 'install') + $common) -Tests
    $h2 = TestCase-Keys 'h2-fast'
    $pg = TestCase-Keys 'pg-full'
    if ($VerifyFreshBaseline -and -not (TestCase-Keys 'pg-legacy-full').SetEquals($pg)) {
        throw 'Legacy/fresh PostgreSQL test case selections differ.'
    }
    $pgOnly = @($pg | Where-Object { -not $h2.Contains($_) })
    $h2Only = @($h2 | Where-Object { -not $pg.Contains($_) })
    if ($pgOnly.Count -eq 0 -or $h2Only.Count -ne 0) { throw 'Unexpected H2/PostgreSQL selection difference.' }
    Write-Output "SELECTION PostgreSQL-only=$($pgOnly.Count); H2-only=$($h2Only.Count); H2 excludes postgres-concurrency explicitly"
    } else {
        $pgOnly = @()
        Write-Output 'FULL REGRESSION NOT RUN in diagnostic-only mode; a full release run remains required.'
    }
    $loadSummary = $null
    $reportSummary = $null
    if ($VerifyReport) {
        $reportDb = 'donation01f_' + $suffix + '_report_http'
        Invoke-Pg 'createdb' @('--no-password', '-h', '127.0.0.1', '-p', "$port", '-U', $dbUser, $reportDb)
        Use-Postgres $reportDb $VerifyFreshBaseline.IsPresent
        Set-RunEnvironment 'DB_BASELINE_VERIFY' $(if ($VerifyFreshBaseline) { 'true' } else { $null })
        Invoke-Maven 'report-http-compile' (@('clean', 'test-compile', '-DskipTests=true') + @($common | Where-Object { $_ -ne '-DskipTests=false' }))
        $reportClasspathFile = Join-Path $OutputRoot 'report-test-classpath.txt'
        Invoke-Maven 'report-classpath' @('-B', '-ntp', 'dependency:build-classpath', '-Dmdep.includeScope=test', "-Dmdep.outputFile=$reportClasspathFile")
        $reportClasspath = (Join-Path $snapshot 'target\test-classes') + ';' + (Join-Path $snapshot 'target\classes') + ';' +
            (Get-Content -LiteralPath $reportClasspathFile -Raw).Trim()
        $reportLog = Join-Path $OutputRoot 'report-http-e2e.log'
        & $java '-Duser.timezone=UTC' '-Dspring.jpa.properties.hibernate.hbm2ddl.halt_on_error=true' -cp $reportClasspath `
            'com.company.project.module.moderation.ReportHttpE2EVerification' *> $reportLog
        $reportExit = $LASTEXITCODE
        Select-String -LiteralPath $reportLog -Pattern '^REPORT ' | ForEach-Object { Write-Output $_.Line }
        if ($reportExit -ne 0) { throw 'Report standalone HTTP/restore failed; sanitized local diagnostics retained.' }
        $reportSummary = Get-Content -LiteralPath (Join-Path $OutputRoot 'report-http-summary.json') -Raw | ConvertFrom-Json
        $reportBackup = Get-Content -LiteralPath (Join-Path $OutputRoot 'report-backup-summary.json') -Raw | ConvertFrom-Json
        if ($reportSummary.routesCovered -ne 8 -or $reportSummary.httpCases -le 0 -or $reportSummary.restoreHttpCases -le 0 -or
                $reportSummary.defaultPolicyCases -le 0 -or $reportSummary.failures -ne 0 -or $reportSummary.blocked -ne 0 -or
                $reportSummary.realIntakeEnabled -ne $false -or $reportBackup.nativeConstraintProbes -ne 6 -or $reportBackup.failures -ne 0) {
            throw 'Report HTTP/restore/default-policy gates incomplete.'
        }
    }
    $transportSummary = $null
    if ($VerifyReportTransport) {
        $transportDb = 'donation01f_' + [guid]::NewGuid().ToString('N') + '_report_http'
        Invoke-Pg 'createdb' @('--no-password', '-h', '127.0.0.1', '-p', "$port", '-U', $dbUser, $transportDb)
        Use-Postgres $transportDb $VerifyFreshBaseline.IsPresent
        Set-RunEnvironment 'DB_BASELINE_VERIFY' $(if ($VerifyFreshBaseline) { 'true' } else { $null })
        Invoke-Maven 'report-transport-compile' (@('clean', 'test-compile', '-DskipTests=true') + @($common | Where-Object { $_ -ne '-DskipTests=false' }))
        $transportClasspathFile = Join-Path $OutputRoot 'report-transport-classpath.txt'
        Invoke-Maven 'report-transport-classpath' @('-B', '-ntp', 'dependency:build-classpath', '-Dmdep.includeScope=test', "-Dmdep.outputFile=$transportClasspathFile")
        $transportClasspath = (Join-Path $snapshot 'target\test-classes') + ';' + (Join-Path $snapshot 'target\classes') + ';' +
            (Get-Content -LiteralPath $transportClasspathFile -Raw).Trim()
        $transportLog = Join-Path $OutputRoot 'report-transport-http.log'
        & $java '-Duser.timezone=UTC' '-Dspring.jpa.properties.hibernate.hbm2ddl.halt_on_error=true' -cp $transportClasspath `
            'com.company.project.module.moderation.ReportTransportHttpVerification' *> $transportLog
        $transportExit = $LASTEXITCODE
        Select-String -LiteralPath $transportLog -Pattern '^REPORT TRANSPORT ' | ForEach-Object { Write-Output $_.Line }
        if ($transportExit -ne 0) { throw 'Report transport HTTP failed; sanitized local diagnostics retained.' }
        $transportSummary = Get-Content -LiteralPath (Join-Path $OutputRoot 'report-transport-summary.json') -Raw | ConvertFrom-Json
        if ($transportSummary.cases -le 0 -or $transportSummary.curlRequests -le 0 -or $transportSummary.wireRequests -le 0 -or
                $transportSummary.failures -ne 0 -or $transportSummary.realReportEnabled -ne $false -or
                $transportSummary.permitsAfterCompletion -ne 0) { throw 'Report transport gates incomplete.' }
    }
    $twoNodeSummary = $null
    if ($VerifyReportTwoNode) {
        $twoNodeDb = 'donation01f_' + [guid]::NewGuid().ToString('N') + '_report_http'
        Invoke-Pg 'createdb' @('--no-password', '-h', '127.0.0.1', '-p', "$port", '-U', $dbUser, $twoNodeDb)
        Use-Postgres $twoNodeDb $VerifyFreshBaseline.IsPresent
        Set-RunEnvironment 'DB_BASELINE_VERIFY' $(if ($VerifyFreshBaseline) { 'true' } else { $null })
        Invoke-Maven 'report-two-node-compile' (@('clean', 'test-compile', '-DskipTests=true') + @($common | Where-Object { $_ -ne '-DskipTests=false' }))
        $twoNodeClasspathFile = Join-Path $OutputRoot 'report-two-node-classpath.txt'
        Invoke-Maven 'report-two-node-classpath' @('-B', '-ntp', 'dependency:build-classpath', '-Dmdep.includeScope=test', "-Dmdep.outputFile=$twoNodeClasspathFile")
        $twoNodeClasspath = (Join-Path $snapshot 'target\test-classes') + ';' + (Join-Path $snapshot 'target\classes') + ';' +
            (Get-Content -LiteralPath $twoNodeClasspathFile -Raw).Trim()
        $twoNodeLog = Join-Path $OutputRoot 'report-two-node-http.log'
        & $java '-Duser.timezone=UTC' '-Dspring.jpa.properties.hibernate.hbm2ddl.halt_on_error=true' -cp $twoNodeClasspath `
            'com.company.project.module.moderation.ReportTwoNodeHttpVerification' *> $twoNodeLog
        $twoNodeExit = $LASTEXITCODE
        Select-String -LiteralPath $twoNodeLog -Pattern '^REPORT TWO-NODE ' | ForEach-Object { Write-Output $_.Line }
        if ($twoNodeExit -ne 0) { throw 'Report two-node HTTP failed; sanitized local diagnostics retained.' }
        $twoNodeSummary = Get-Content -LiteralPath (Join-Path $OutputRoot 'report-two-node-summary.json') -Raw | ConvertFrom-Json
        if ($twoNodeSummary.cases -le 0 -or $twoNodeSummary.curlRequests -le 0 -or $twoNodeSummary.processes -ne 2 -or
                $twoNodeSummary.failures -ne 0 -or $twoNodeSummary.realReportEnabled -ne $false -or $twoNodeSummary.permits -ne 0) {
            throw 'Report two-node HTTP gates incomplete.'
        }
    }
    $reportRecoverySummary = $null
    if ($VerifyReportRecovery) {
        $recoveryDb = 'donation01f_' + [guid]::NewGuid().ToString('N') + '_report_http'
        Invoke-Pg 'createdb' @('--no-password', '-h', '127.0.0.1', '-p', "$port", '-U', $dbUser, $recoveryDb)
        Use-Postgres $recoveryDb $VerifyFreshBaseline.IsPresent
        Set-RunEnvironment 'DB_BASELINE_VERIFY' $(if ($VerifyFreshBaseline) { 'true' } else { $null })
        Invoke-Maven 'report-recovery-compile' (@('clean', 'test-compile', '-DskipTests=true') + @($common | Where-Object { $_ -ne '-DskipTests=false' }))
        $reportRecoveryClasspathFile = Join-Path $OutputRoot 'report-recovery-classpath.txt'
        Invoke-Maven 'report-recovery-classpath' @('-B', '-ntp', 'dependency:build-classpath', '-Dmdep.includeScope=test', "-Dmdep.outputFile=$reportRecoveryClasspathFile")
        $reportRecoveryClasspath = (Join-Path $snapshot 'target\test-classes') + ';' + (Join-Path $snapshot 'target\classes') + ';' +
            (Get-Content -LiteralPath $reportRecoveryClasspathFile -Raw).Trim()
        $reportRecoveryLog = Join-Path $OutputRoot 'report-recovery-http.log'
        & $java '-Duser.timezone=UTC' '-Dspring.jpa.properties.hibernate.hbm2ddl.halt_on_error=true' -cp $reportRecoveryClasspath `
            'com.company.project.module.moderation.ReportRecoveryHttpVerification' *> $reportRecoveryLog
        $reportRecoveryExit = $LASTEXITCODE
        Select-String -LiteralPath $reportRecoveryLog -Pattern '^REPORT RECOVERY ' | ForEach-Object { Write-Output $_.Line }
        if ($reportRecoveryExit -ne 0) { throw 'Report recovery quarantine drill failed; private sanitized diagnostics retained.' }
        $reportRecoverySummary = Get-Content -LiteralPath (Join-Path $OutputRoot 'report-recovery-summary.json') -Raw | ConvertFrom-Json
        if ($reportRecoverySummary.quarantineCurlRequests -ne 39 -or $reportRecoverySummary.restartProcesses -ne 3 -or
                $reportRecoverySummary.failures -ne 0 -or $reportRecoverySummary.workerInvocations -ne 0 -or
                $reportRecoverySummary.realReportEnabled -ne $false -or $reportRecoverySummary.releaseImplemented -ne $false) {
            throw 'Report recovery quarantine evidence incomplete.'
        }
    }
    $websiteLoadSummary = $null
    $sharingRecoverySummary = $null
    if ($VerifySharingRecovery) {
        $sharingRecoveryDb = 'donation01f_' + $suffix + '_website_local'
        Invoke-Pg 'createdb' @('--no-password', '-h', '127.0.0.1', '-p', "$port", '-U', $dbUser, $sharingRecoveryDb)
        Set-RunEnvironment 'SHARING_RECOVERY_VERIFY' 'true'
        Set-RunEnvironment 'SHARING_RECOVERY_CLOCK' ([DateTime]::UtcNow.ToString("yyyy-MM-dd'T'HH:mm:ss'Z'"))
        Set-RunEnvironment 'DB_BASELINE_VERIFY' $(if ($VerifyFreshBaseline) { 'true' } else { $null })
        Use-Postgres $sharingRecoveryDb $VerifyFreshBaseline.IsPresent
        Invoke-Maven 'sharing-recovery-compile' (@('clean', 'test-compile', '-DskipTests=true') + @($common | Where-Object { $_ -ne '-DskipTests=false' }))
        $recoveryClasspathFile = Join-Path $OutputRoot 'sharing-recovery-classpath.txt'
        Invoke-Maven 'sharing-recovery-classpath' @('-B', '-ntp', 'dependency:build-classpath', '-Dmdep.includeScope=test', "-Dmdep.outputFile=$recoveryClasspathFile")
        $recoveryClasspath = (Join-Path $snapshot 'target\test-classes') + ';' + (Join-Path $snapshot 'target\classes') + ';' +
            (Get-Content -LiteralPath $recoveryClasspathFile -Raw).Trim()
        $recoveryLog = Join-Path $OutputRoot 'sharing-recovery.log'
        & $java '-Duser.timezone=UTC' -cp $recoveryClasspath 'com.company.project.module.website.SharingRecoveryVerification' *> $recoveryLog
        $recoveryExit = $LASTEXITCODE
        Select-String -LiteralPath $recoveryLog -Pattern '^SHARING RECOVERY ' | ForEach-Object { Write-Output $_.Line }
        if ($recoveryExit -ne 0) { throw 'Scoped sharing recovery gate failed; private diagnostics retained.' }
        $sharingRecoverySummary = Get-Content -LiteralPath (Join-Path $OutputRoot 'sharing-recovery-summary.json') -Raw | ConvertFrom-Json
        if ($sharingRecoverySummary.passed -le 0 -or $sharingRecoverySummary.failures -ne 0 -or $sharingRecoverySummary.activation -ne $false) {
            throw 'Scoped sharing recovery summary incomplete.'
        }
    }
    if ($VerifyWebsiteLoad) {
        $websiteLoadDb = 'donation01f_' + $suffix + '_website_load'
        Invoke-Pg 'createdb' @('--no-password', '-h', '127.0.0.1', '-p', "$port", '-U', $dbUser, $websiteLoadDb)
        Set-RunEnvironment 'WEBSITE_LOAD_VERIFY' 'true'
        Set-RunEnvironment 'WEBSITE_LOAD_KEY' (New-RunSecret)
        Set-RunEnvironment 'WEBSITE_LOAD_CLOCK' ([DateTime]::UtcNow.ToString("yyyy-MM-dd'T'HH:mm:ss'Z'"))
        Set-RunEnvironment 'DB_BASELINE_VERIFY' $(if ($VerifyFreshBaseline) { 'true' } else { $null })
        Use-Postgres $websiteLoadDb $VerifyFreshBaseline.IsPresent
        if ($WebsiteMultiprocessOnly) {
            Invoke-Maven 'website-load-compile' (@('clean', 'test-compile', '-DskipTests=true') + @($common | Where-Object { $_ -ne '-DskipTests=false' }))
            Write-Output 'WEBSITE SCALE TESTS NOT RUN in multiprocess-only diagnostic.'
        } else {
            Invoke-Maven 'pg-website-load' (@('clean', 'test', '-Dtest=WebsiteLoadVerification') + $common) -Tests
            Select-String -LiteralPath (Join-Path $OutputRoot 'pg-website-load.log') -Pattern '^WEBSITE LOAD ' |
                ForEach-Object { Write-Output $_.Line }
        }
        $websiteClasspathFile = Join-Path $OutputRoot 'website-load-classpath.txt'
        Invoke-Maven 'website-load-classpath' @('-B', '-ntp', 'dependency:build-classpath', '-Dmdep.includeScope=test', "-Dmdep.outputFile=$websiteClasspathFile")
        $websiteClasspath = (Join-Path $snapshot 'target\test-classes') + ';' + (Join-Path $snapshot 'target\classes') + ';' +
            (Get-Content -LiteralPath $websiteClasspathFile -Raw).Trim()
        $websiteLoadLog = Join-Path $OutputRoot 'website-multiprocess.log'
        & $java '-Duser.timezone=UTC' -cp $websiteClasspath 'com.company.project.module.website.WebsiteMultiProcessVerification' *> $websiteLoadLog
        $websiteLoadExit = $LASTEXITCODE
        Select-String -LiteralPath $websiteLoadLog -Pattern '^WEBSITE MULTIPROCESS ' | ForEach-Object { Write-Output $_.Line }
        if ($websiteLoadExit -ne 0) { throw 'Website multiprocess gate failed; private sanitized diagnostics retained.' }
        $websiteLoadSummary = Get-Content -LiteralPath (Join-Path $OutputRoot 'website-multiprocess-summary.json') -Raw | ConvertFrom-Json
        $websiteScales = @(Get-ChildItem -LiteralPath $OutputRoot -Filter 'website-load-scale-*.json')
        if ($websiteLoadSummary.processes -ne 2 -or $websiteLoadSummary.passed -ne 11 -or $websiteLoadSummary.failures -ne 0 -or
                (-not $WebsiteMultiprocessOnly -and $websiteScales.Count -ne 2)) { throw 'Website load gates incomplete.' }
    }
    if ($VerifyDonationLoad) {
        $loadDb = 'donation01f_' + $suffix + '_load'
        Invoke-Pg 'createdb' @('--no-password', '-h', '127.0.0.1', '-p', "$port", '-U', $dbUser, $loadDb)
        Set-RunEnvironment 'DONATION_LOAD_VERIFY' 'true'
        Set-RunEnvironment 'DB_BASELINE_VERIFY' $(if ($VerifyFreshBaseline) { 'true' } else { $null })
        Use-Postgres $loadDb $VerifyFreshBaseline.IsPresent
        $selection = 'DonationLoadVerification'
        if ($DonationLoadFilter) { $selection += '#' + $DonationLoadFilter }
        Invoke-Maven 'pg-load' (@('clean', 'test', "-Dtest=$selection") + $common) -Tests
        Select-String -LiteralPath (Join-Path $OutputRoot 'pg-load.log') -Pattern '^DONATION LOAD ' |
            ForEach-Object { Write-Output $_.Line }
        $loadSummary = @(Get-ChildItem -LiteralPath $OutputRoot -Filter 'load-*.json' | ForEach-Object {
            Get-Content -LiteralPath $_.FullName -Raw | ConvertFrom-Json
        })
        if ($loadSummary.Count -eq 0) { throw 'Missing load verification metrics.' }
    }
    foreach ($name in $sourceHashes.Keys) {
        if ((Get-FileHash -LiteralPath (Join-Path $projectRoot $name)).Hash -ne $sourceHashes[$name] -or
                (Get-FileHash -LiteralPath (Join-Path $snapshot $name)).Hash -ne $sourceHashes[$name]) { throw 'Source changed during verification.' }
    }
    if ((& git -C $projectRoot rev-parse HEAD).Trim() -ne $initialHead -or
            (& git -C $projectRoot branch --show-current).Trim() -ne $initialBranch) { throw 'Git branch/HEAD changed.' }
    [pscustomobject]@{ PostgreSQL = $version; SourceInputs = $sourceHashes.Count; PostgreSQLOnlyCases = $pgOnly.Count;
        Http = $httpSummary; Website = $websiteSummary; Report = $reportSummary; ReportTransport = $transportSummary; ReportTwoNode = $twoNodeSummary; ReportRecovery = $reportRecoverySummary; WebsiteLoad = $websiteLoadSummary; SharingRecovery = $sharingRecoverySummary;
        Baseline = $baselineSummary; Load = $loadSummary; Maven = @($results) } | ConvertTo-Json -Depth 8 |
        Set-Content -LiteralPath (Join-Path $OutputRoot 'verification-summary.json') -Encoding utf8
    Write-Output "SOURCE snapshot PASS: $($sourceHashes.Count) byte-identical inputs; builds ran in owned source snapshot"
} finally {
    if ($clusterOwned -and (Test-Path -LiteralPath (Join-Path $data 'postmaster.pid'))) {
        $owned = Get-Content -LiteralPath (Join-Path $data 'postmaster.pid')
        if ([IO.Path]::GetFullPath($owned[1]) -ne [IO.Path]::GetFullPath($data)) { throw 'Refusing to stop an unowned cluster.' }
        Invoke-Pg 'pg_ctl' @('-D', $data, '-m', 'fast', '-t', '180', '-w', 'stop')
        Write-Output 'CLEANUP owned PostgreSQL cluster stopped.'
    }
    foreach ($name in $environment.Keys) {
        if ($null -eq $environment[$name]) {
            Remove-Item -LiteralPath ('Env:' + $name) -ErrorAction SilentlyContinue
        } else {
            [Environment]::SetEnvironmentVariable($name, $environment[$name], 'Process')
        }
    }
    Pop-Location
}
if (Test-Path -LiteralPath (Join-Path $data 'postmaster.pid')) { throw 'Owned postmaster still running.' }
Assert-TestPortFree
if ($WebsiteLoadOnly) {
    Write-Output 'WEBSITE LOAD DIAGNOSTIC SUCCESS; full regression NOT RUN; no real sharing policy acceptance.'
} elseif ($DonationLoadOnly) {
    Write-Output 'DONATION LOAD DIAGNOSTIC SUCCESS; full regression NOT RUN; no real provider acceptance.'
} elseif ($SharingRecoveryOnly) {
    Write-Output 'SHARING RECOVERY DIAGNOSTIC SUCCESS; full regression NOT RUN; operational activation remains closed.'
} elseif ($ReportFoundationOnly) {
    Write-Output "REPORT DIAGNOSTIC SUCCESS; full regression NOT RUN; Report HTTP opt-in=$($VerifyReport.IsPresent); transport opt-in=$($VerifyReportTransport.IsPresent); two-node opt-in=$($VerifyReportTwoNode.IsPresent); recovery opt-in=$($VerifyReportRecovery.IsPresent); real policies remain closed."
} else {
    Write-Output 'DONATION-01F VERIFICATION SUCCESS; no existing database migration or production provider acceptance.'
}
