param(
    [string]$BaseUrl = "http://localhost:8080",
    [int]$Requests = 40,
    [string]$ApiKey = ""
)

$headers = @{ "Content-Type" = "application/json" }
if ($ApiKey -ne "") {
    $headers["X-API-Key"] = $ApiKey
}

$methods = @("UPI •• bench@okaxis", "RuPay •••• 6071", "VISA •••• 4242", "NetBanking • HDFC")
$latencies = New-Object System.Collections.Generic.List[double]
$succeeded = 0
$failovers = 0
$failed = 0
$recovering = 0

Write-Host "Running RelayPay INR benchmark: $Requests requests against $BaseUrl ..." -ForegroundColor Cyan
$totalSw = [System.Diagnostics.Stopwatch]::StartNew()

for ($i = 1; $i -le $Requests; $i++) {
    $amt = (Get-Random -Minimum 499 -Maximum 49999) * 100
    $method = $methods[(Get-Random -Minimum 0 -Maximum $methods.Count)]
    $idem = "bench_" + [guid]::NewGuid().ToString("N").Substring(0, 16)
    $body = @{
        amountCents   = $amt
        currency      = "INR"
        paymentMethod = $method
        customerEmail = "bench@relaypay.in"
        description   = "Benchmark payment #$i"
    } | ConvertTo-Json

    $sw = [System.Diagnostics.Stopwatch]::StartNew()
    try {
        $reqHeaders = $headers.Clone()
        $reqHeaders["Idempotency-Key"] = $idem
        $res = Invoke-RestMethod -Method Post -Uri "$BaseUrl/api/v1/payments" -Headers $reqHeaders -Body $body -TimeoutSec 15
        $sw.Stop()
        $latencies.Add($sw.Elapsed.TotalMilliseconds)

        if ($res.status -eq "SUCCEEDED" -or $res.status -eq "RECOVERED") { $succeeded++ }
        elseif ($res.status -eq "RECOVERING") { $recovering++ }
        else { $failed++ }
        if ($res.failoverUsed) { $failovers++ }
    } catch {
        $sw.Stop()
        $latencies.Add($sw.Elapsed.TotalMilliseconds)
        $failed++
    }
}

$totalSw.Stop()
$sorted = $latencies | Sort-Object
function Get-Percentile([double[]]$arr, [double]$p) {
    if ($arr.Count -eq 0) { return 0 }
    $idx = [Math]::Floor($p * ($arr.Count - 1))
    return [Math]::Round($arr[$idx], 1)
}

$throughput = [Math]::Round($Requests / [Math]::Max(0.001, $totalSw.Elapsed.TotalSeconds), 2)
Write-Host ""
Write-Host "=== RelayPay Benchmark Summary ===" -ForegroundColor Green
Write-Host "Total requests : $Requests"
Write-Host "Succeeded      : $succeeded"
Write-Host "Failover saves : $failovers"
Write-Host "Recovering     : $recovering"
Write-Host "Failed         : $failed"
Write-Host "Throughput     : $throughput req/s (sequential)"
Write-Host "Latency P50    : $(Get-Percentile $sorted 0.50) ms"
Write-Host "Latency P95    : $(Get-Percentile $sorted 0.95) ms"
Write-Host "Latency P99    : $(Get-Percentile $sorted 0.99) ms"
