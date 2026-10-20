param([switch]$WriteNewBaseline)

$ErrorActionPreference = 'Stop'
$root = Split-Path -Parent $PSScriptRoot
$legacy = Join-Path $root 'src/main/resources/db/migration'
$archive = Join-Path $root 'docs/db-baseline/legacy-20261012'
$target = Join-Path $root 'src/main/resources/db/fresh-baseline/V1__vietlineage_fresh_baseline.sql'
$names = @('V1__baseline.sql','V2__donation_foundation.sql','V3__donation_financial_history.sql','V4__donation_in_app_notifications.sql')
$utf8 = [Text.UTF8Encoding]::new($false, $true)
$manifest = [Collections.Generic.List[object]]::new()
$sql = [Text.StringBuilder]::new()
[void]$sql.Append("-- VietLineage consolidated fresh baseline, 2026-10-12.`n-- New empty PostgreSQL 16 databases only; protected by postgres,postgres-fresh.`n-- Legacy db/migration remains immutable for existing histories. No seed data/providers.`n")
foreach ($name in $names) {
    $path = Join-Path $legacy $name
    $bytes = [IO.File]::ReadAllBytes($path)
    $sha = (Get-FileHash -LiteralPath $path -Algorithm SHA256).Hash
    $manifest.Add([pscustomobject]@{File=$name;Bytes=$bytes.Length;SHA256=$sha})
    $body = $utf8.GetString($bytes).TrimStart([char]0xFEFF).Replace("`r`n","`n").TrimEnd()
    [void]$sql.Append("`n-- Protected source: $name SHA256=$sha`n")
    # Flyway normally restores its default schema between legacy migration files.
    [void]$sql.Append("SET search_path = public;`n")
    [void]$sql.Append($body + "`n")
}
[void]$sql.Append("`nSET search_path = public;`n")
$expected = $sql.ToString()
if ($WriteNewBaseline) {
    if (Test-Path -LiteralPath $target) { throw 'Fresh V1 exists; never regenerate/overwrite an applied baseline.' }
    if (Test-Path -LiteralPath $archive) { throw 'Legacy snapshot exists; never overwrite it.' }
    New-Item -ItemType Directory -Path $archive | Out-Null
    New-Item -ItemType Directory -Path (Split-Path -Parent $target) -Force | Out-Null
    foreach ($name in $names) { Copy-Item -LiteralPath (Join-Path $legacy $name) -Destination (Join-Path $archive $name) }
    [IO.File]::WriteAllText((Join-Path $archive 'manifest.json'), ($manifest | ConvertTo-Json), $utf8)
    [IO.File]::WriteAllText($target, $expected, $utf8)
}
if (-not (Test-Path -LiteralPath $target) -or [IO.File]::ReadAllText($target, $utf8) -cne $expected) {
    throw 'Fresh baseline does not match the protected source chain.'
}
foreach ($entry in $manifest) {
    if ((Get-FileHash -LiteralPath (Join-Path $archive $entry.File)).Hash -ne $entry.SHA256) {
        throw 'Legacy snapshot byte hash differs.'
    }
}
Write-Output ('BASELINE source/snapshot check PASS; legacy files=' + $names.Count + '; fresh SHA256=' + (Get-FileHash -LiteralPath $target).Hash)
