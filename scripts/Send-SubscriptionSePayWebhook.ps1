[CmdletBinding()]
param(
    [string]$BaseUrl = 'http://localhost:8080',
    [string]$OrderCode,
    [ValidateRange(0, 999999999999)][long]$Amount = 0,
    [string]$AccountNumber,
    [string]$VirtualAccount,
    [string]$Gateway,
    [string]$ApiKey,
    [long]$TransactionId = 0,
    [string]$TransactionDate,
    [ValidateSet('in', 'out')][string]$TransferType = 'in',
    [long]$ClanId = 0,
    [string]$PlanCode,
    [long]$PlanVersion = -1,
    [string]$AccessToken,
    [string]$IdempotencyKey,
    [switch]$NoEnvFile,
    [switch]$DryRun
)

$ErrorActionPreference = 'Stop'
$projectRoot = Split-Path -Parent $PSScriptRoot

$fileEnv = @{}
if (-not $NoEnvFile) {
    $envFile = Join-Path $projectRoot '.env'
    if (Test-Path -LiteralPath $envFile) {
        Get-Content -LiteralPath $envFile | ForEach-Object {
            if ($_ -match '^\s*([A-Za-z_][A-Za-z0-9_]*)\s*=\s*(.*)$') {
                $name = $Matches[1]
                $value = $Matches[2].Trim()
                if ($value.Length -ge 2 -and (($value.StartsWith('"') -and $value.EndsWith('"')) -or ($value.StartsWith("'") -and $value.EndsWith("'")))) {
                    $value = $value.Substring(1, $value.Length - 2)
                }
                $fileEnv[$name] = $value
            }
        }
    }
}

function Resolve-Setting {
    param([string]$Name, [bool]$Bound, [AllowNull()][string]$Value, [string]$Fallback = '')
    if ($Bound) { return $Value }
    $processValue = [Environment]::GetEnvironmentVariable($Name, 'Process')
    if (-not [string]::IsNullOrWhiteSpace($processValue)) { return $processValue }
    if ($fileEnv.ContainsKey($Name)) { return $fileEnv[$Name] }
    return $Fallback
}

function Get-VietnamNow {
    foreach ($id in @('SE Asia Standard Time', 'Asia/Ho_Chi_Minh')) {
        try { return [TimeZoneInfo]::ConvertTime([DateTimeOffset]::UtcNow, [TimeZoneInfo]::FindSystemTimeZoneById($id)) } catch { }
    }
    return [DateTimeOffset]::Now
}

function Get-ErrorDetail {
    param($ErrorRecord)
    $response = $ErrorRecord.Exception.Response
    if ($null -eq $response) { return $ErrorRecord.Exception.Message }
    $status = ''
    try { $status = [int]$response.StatusCode } catch { }
    $content = ''
    try {
        if ($null -ne $response.Content -and $null -ne $response.Content.ReadAsStringAsync) {
            $content = $response.Content.ReadAsStringAsync().GetAwaiter().GetResult()
        } elseif ($null -ne $response.GetResponseStream) {
            $reader = New-Object IO.StreamReader($response.GetResponseStream())
            try { $content = $reader.ReadToEnd() } finally { $reader.Dispose() }
        }
    } catch { }
    if ($content.Length -gt 800) { $content = $content.Substring(0, 800) }
    $message = if ($status -ne '') { "HTTP $status $content" } else { $ErrorRecord.Exception.Message }
    return $message.Trim()
}

function Invoke-JsonApi {
    param([string]$Method, [string]$Path, [string]$Token, [string]$Json, [string]$Key)
    $headers = @{}
    if ($Token) { $headers['Authorization'] = "Bearer $Token" }
    if ($Key) { $headers['Idempotency-Key'] = $Key }
    $arguments = @{
        Method = $Method
        Uri = $BaseUrl.TrimEnd('/') + $Path
        Headers = $headers
        UseBasicParsing = $true
    }
    if (-not [string]::IsNullOrEmpty($Json)) {
        $arguments.Body = [Text.Encoding]::UTF8.GetBytes($Json)
        $arguments.ContentType = 'application/json; charset=utf-8'
    }
    try {
        $response = Invoke-WebRequest @arguments
        if ([string]::IsNullOrWhiteSpace($response.Content)) { return $null }
        return ($response.Content | ConvertFrom-Json)
    } catch {
        throw "API $Method $Path failed: $(Get-ErrorDetail $_)"
    }
}

$BaseUrl = $BaseUrl.TrimEnd('/')
if ($BaseUrl -notmatch '^https?://') { throw 'BaseUrl must be an absolute http(s) URL.' }

$ApiKey = Resolve-Setting 'SUBSCRIPTION_SEPAY_IPN_API_KEY' ($PSBoundParameters.ContainsKey('ApiKey')) $ApiKey
$AccountNumber = Resolve-Setting 'SUBSCRIPTION_SEPAY_ACCOUNT_NUMBER' ($PSBoundParameters.ContainsKey('AccountNumber')) $AccountNumber
$VirtualAccount = Resolve-Setting 'SUBSCRIPTION_SEPAY_VIRTUAL_ACCOUNT' ($PSBoundParameters.ContainsKey('VirtualAccount')) $VirtualAccount
$Gateway = Resolve-Setting 'SUBSCRIPTION_SEPAY_BANK_CODE' ($PSBoundParameters.ContainsKey('Gateway')) $Gateway
$AccessToken = Resolve-Setting 'VIETLINEAGE_ACCESS_TOKEN' ($PSBoundParameters.ContainsKey('AccessToken')) $AccessToken

$createdOrder = $null
if (-not $OrderCode) {
    if (-not $AccessToken -or $ClanId -le 0 -or -not $PlanCode -or $PlanVersion -lt 0) {
        throw 'Provide -OrderCode and -Amount, or -AccessToken -ClanId -PlanCode -PlanVersion to create an order first.'
    }
    if (-not $IdempotencyKey) {
        $IdempotencyKey = 'sepay-sim-' + [guid]::NewGuid().ToString('N').Substring(0, 20)
    }
    $orderRequest = @{ planCode = $PlanCode; planVersion = $PlanVersion } | ConvertTo-Json -Compress
    $created = Invoke-JsonApi 'POST' "/api/v1/clans/$ClanId/subscription-orders" $AccessToken $orderRequest $IdempotencyKey
    $createdOrder = $created.data
    if ($null -eq $createdOrder) { throw 'Order creation returned no data.' }
    if ($createdOrder.paymentProvider -ne 'SEPAY') {
        throw "Order provider is '$($createdOrder.paymentProvider)', not SEPAY. Enable SUBSCRIPTION_SEPAY_ENABLED and restart the backend."
    }
    $OrderCode = $createdOrder.orderCode
    $Amount = [long]$createdOrder.amount
    if (-not $AccountNumber -and -not $VirtualAccount -and $createdOrder.transfer) {
        $AccountNumber = [string]$createdOrder.transfer.accountNumber
    }
    if ($createdOrder.state -and $createdOrder.state -ne 'PENDING') {
        Write-Warning "Order $OrderCode is in state $($createdOrder.state); settlement only applies to PENDING orders."
    }
} elseif ($Amount -le 0) {
    if (-not $AccessToken) { throw 'Amount is required when no access token is supplied.' }
    $list = Invoke-JsonApi 'GET' '/api/v1/me/subscription-orders?page=0&size=50' $AccessToken $null
    $match = @($list.data.content) | Where-Object { $_.orderCode -eq $OrderCode } | Select-Object -First 1
    if ($null -eq $match) { throw "Order $OrderCode was not found in your orders." }
    $Amount = [long]$match.amount
    if ($match.paymentProvider -ne 'SEPAY') { throw 'Order was not created with the SEPAY provider.' }
}

$OrderCode = ([string]$OrderCode).Trim().ToUpperInvariant()
if ($OrderCode -notmatch '^VLS[A-F0-9]{16}$') { throw 'OrderCode must look like VLS followed by 16 hexadecimal characters.' }
if ($Amount -le 0) { throw 'Amount must be a positive VND integer.' }
if ([string]::IsNullOrWhiteSpace($AccountNumber) -or $AccountNumber -notmatch '^[0-9]{6,64}$') {
    throw 'AccountNumber (platform receiving account) is required: pass -AccountNumber or set SUBSCRIPTION_SEPAY_ACCOUNT_NUMBER.'
}
if ($VirtualAccount -and $VirtualAccount -notmatch '^[A-Za-z0-9]{1,64}$') {
    throw 'VirtualAccount must be 1-64 alphanumeric characters.'
}
if ([string]::IsNullOrWhiteSpace($Gateway)) { $Gateway = 'MBBank' }
if ($Gateway.Length -gt 64 -or $Gateway.Trim().Length -eq 0) { throw 'Gateway must be 1-64 non-blank characters.' }

if ($TransactionId -le 0) {
    $stamp = [DateTimeOffset]::UtcNow.ToUnixTimeMilliseconds().ToString()
    $TransactionId = [long]($stamp + (Get-Random -Minimum 1000 -Maximum 9999).ToString())
}

$vietnamNow = Get-VietnamNow
if (-not $TransactionDate) {
    $TransactionDate = $vietnamNow.ToString('yyyy-MM-dd HH:mm:ss', [Globalization.CultureInfo]::InvariantCulture)
}
$parsedDate = [datetime]::MinValue
if (-not [datetime]::TryParseExact($TransactionDate, 'yyyy-MM-dd HH:mm:ss', [Globalization.CultureInfo]::InvariantCulture, [Globalization.DateTimeStyles]::None, [ref]$parsedDate)) {
    throw 'TransactionDate must be in yyyy-MM-dd HH:mm:ss (Vietnam time).'
}
if ($parsedDate -gt $vietnamNow.DateTime.AddSeconds(5)) {
    Write-Warning 'TransactionDate is in the future; the backend will keep the event pending (CLOCK_AHEAD).'
}

$payload = [ordered]@{
    id = $TransactionId
    gateway = $Gateway
    transactionDate = $TransactionDate
    accountNumber = $AccountNumber
    subAccount = if ($VirtualAccount) { $VirtualAccount } else { '' }
    code = $OrderCode
    content = "Thanh toan goi $OrderCode"
    transferType = $TransferType
    description = ''
    transferAmount = $Amount
    accumulated = 0
    referenceCode = ''
}
$json = $payload | ConvertTo-Json -Compress
$endpoint = $BaseUrl + '/api/v1/subscriptions/payments/sepay/ipn'

if ($DryRun) {
    Write-Output "POST $endpoint"
    Write-Output 'Authorization: Apikey <SUBSCRIPTION_SEPAY_IPN_API_KEY>'
    Write-Output $json
    return
}

if ([string]::IsNullOrWhiteSpace($ApiKey)) {
    throw 'ApiKey is required: pass -ApiKey or set SUBSCRIPTION_SEPAY_IPN_API_KEY.'
}

try {
    $response = Invoke-WebRequest -Method Post -Uri $endpoint -UseBasicParsing `
        -Headers @{ Authorization = "Apikey $ApiKey" } `
        -ContentType 'application/json; charset=utf-8' `
        -Body ([Text.Encoding]::UTF8.GetBytes($json))
    Write-Output ("SePay webhook accepted: HTTP {0} {1}" -f [int]$response.StatusCode, $response.Content)
} catch {
    $detail = Get-ErrorDetail $_
    $hint = switch -Regex ($detail) {
        '^HTTP 401' { 'IPN API key does not match SUBSCRIPTION_SEPAY_IPN_API_KEY on the backend.' }
        '^HTTP 400' { 'Payload failed validation; check order code, amount, account and date format.' }
        '^HTTP 409' { 'Same transaction id was already used with a different payload.' }
        '^HTTP 503' { 'Subscription SePay is disabled or misconfigured on the backend (SUBSCRIPTION_SEPAY_ENABLED and related env).' }
        default { 'Check the backend log for the subscription SePay event state.' }
    }
    throw "SePay webhook failed: $detail $hint"
}

if ($AccessToken -and $ClanId -gt 0) {
    Start-Sleep -Milliseconds 400
    $subscription = Invoke-JsonApi 'GET' "/api/v1/clans/$ClanId/subscription" $AccessToken $null
    Write-Output ("Clan {0} subscription: plan={1} starts={2} ends={3}" -f $ClanId,
        $subscription.data.planCode, $subscription.data.startsAt, $subscription.data.endsAt)
    if ($subscription.data.planCode -eq 'FREE') {
        Write-Warning 'Plan is still FREE; the event was admitted but may be in REVIEW (unknown order, account/amount mismatch or expired checkout).'
    }
}
