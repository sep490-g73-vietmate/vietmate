<#
.SYNOPSIS
  Measures the response time of VietMate for the performance requirements of the SRS (Report 3, IV.2.2).

.DESCRIPTION
  Each virtual user signs in with its own session (demo accounts of Demo/demo_setup.sql) and sends requests
  one after another; all users run at the same time. Every request is timed from sending to the last byte.
  The script writes every request to a CSV file and prints the 95th percentile (p95), the share of requests
  within the limit, the errors and PASS / FAIL.

  Profiles:
    pages  - NFR-PER-01: ordinary pages and database-backed operations, limit 3,000 ms, 20 users
    search - NFR-PER-02: search and filter of published trips, limit 3,000 ms, 20 users
             (load tools/perf/perf-seed-1000-trips.sql first so that 1,000 published trips exist)
    ai     - NFR-PER-03: AI itinerary generation, limit 180,000 ms; runs the requests one after another and
             spends AI coins of the account (10 coins per request)

  PASS when p95 <= limit and no request failed (HTTP status 400 or more, or a network error).

.EXAMPLE
  powershell -ExecutionPolicy Bypass -File tools\perf\perf-test.ps1 -Profile pages
  powershell -ExecutionPolicy Bypass -File tools\perf\perf-test.ps1 -Profile search -Users 20 -RequestsPerUser 30
  powershell -ExecutionPolicy Bypass -File tools\perf\perf-test.ps1 -Profile ai -Requests 5
#>
param(
  [ValidateSet('pages', 'search', 'ai')] [string]$Profile = 'pages',
  [string]$BaseUrl = 'http://localhost:8091',
  [int]$Users = 20,
  [int]$RequestsPerUser = 25,
  [int]$Requests = 5,
  [string]$Password = 'Vietmate@123',
  [string[]]$Accounts = @('an', 'binh', 'chi', 'dung', 'em', 'giang', 'hai'),
  [string]$OutDir = (Join-Path $PSScriptRoot 'results')
)
$ErrorActionPreference = 'Stop'
Add-Type -AssemblyName System.Net.Http
New-Item -ItemType Directory -Force $OutDir | Out-Null
$limitMs = if ($Profile -eq 'ai') { 180000 } else { 3000 }

# Vietnamese words are written with \u escapes so that the file stays plain ASCII
function U([string]$s) { [regex]::Unescape($s) }
$destinations = @((U 'Hà Giang'), (U 'Đà Lạt'), (U 'Đà Nẵng'), (U 'Hội An'),
                  (U 'Phú Quốc'), (U 'Hà Nội'), (U 'Huế'), (U 'Ninh Bình'))

$worker = {
  param($id, $base, $email, $password, $profile, $count, $destinations)
  Add-Type -AssemblyName System.Net.Http
  $handler = New-Object System.Net.Http.HttpClientHandler
  $handler.CookieContainer = New-Object System.Net.CookieContainer
  $handler.AllowAutoRedirect = $true
  $client = New-Object System.Net.Http.HttpClient($handler)
  $client.Timeout = [TimeSpan]::FromSeconds(240)
  $client.DefaultRequestHeaders.UserAgent.ParseAdd('Mozilla/5.0 (VietMate perf-test)')
  $rows = New-Object System.Collections.ArrayList
  function Csrf([string]$html) { $m = [regex]::Match($html, 'name="_csrf"\s+value="([^"]+)"'); if ($m.Success) { $m.Groups[1].Value } else { '' } }
  function Timed([string]$method, [string]$path, $form) {
    $sw = [Diagnostics.Stopwatch]::StartNew(); $status = 0; $err = ''; $body = ''
    try {
      if ($method -eq 'GET') { $resp = $client.GetAsync($base + $path).Result }
      else { $content = New-Object System.Net.Http.FormUrlEncodedContent($form); $resp = $client.PostAsync($base + $path, $content).Result }
      $body = $resp.Content.ReadAsStringAsync().Result
      $status = [int]$resp.StatusCode
      $final = $resp.RequestMessage.RequestUri.AbsolutePath
    } catch { $err = $_.Exception.GetBaseException().Message; $final = '' }
    $sw.Stop()
    return [pscustomobject]@{ user = $id; method = $method; path = $path; final = $final; status = $status; ms = [int]$sw.ElapsedMilliseconds; error = $err; body = $body }
  }
  # sign in (not counted)
  $page = Timed 'GET' '/sign-in' $null
  $form = New-Object 'System.Collections.Generic.Dictionary[string,string]'
  $form['username'] = $email; $form['password'] = $password; $form['_csrf'] = (Csrf $page.body)
  $login = Timed 'POST' '/sign-in' $form
  if ($login.final -like '/sign-in*') { return @([pscustomobject]@{ user = $id; method = 'POST'; path = '/sign-in'; final = $login.final; status = $login.status; ms = $login.ms; error = 'SIGN-IN FAILED'; body = '' }) }
  $rnd = New-Object System.Random($id)
  $pages = @('/', '/discover', '/itineraries', '/notifications', '/account/profile', '/discover/3', '/recommended-trips', '/ai/coins', '/history', '/join-requests')
  for ($k = 0; $k -lt $count; $k++) {
    if ($profile -eq 'pages') { $path = $pages[$k % $pages.Count] }
    elseif ($profile -eq 'search') {
      $d = [Uri]::EscapeDataString($destinations[$rnd.Next($destinations.Count)])
      $filters = @('', '&style=BALANCED', '&maxBudget=3000000', '&minBudget=1500000&maxBudget=4000000', '&sort=budget', '&style=ADVENTUROUS&sort=soon', '&sort=match', '&sort=new')
      $path = '/discover?q=' + $d + $filters[$rnd.Next($filters.Count)] + '&page=' + $rnd.Next(3)
    } else {
      $newPage = Timed 'GET' '/itineraries/new' $null
      $f = New-Object 'System.Collections.Generic.Dictionary[string,string]'
      $f['_csrf'] = (Csrf $newPage.body); $f['destination'] = $destinations[$rnd.Next($destinations.Count)]
      $f['dayCount'] = '2'; $f['nightCount'] = '1'; $f['partySize'] = '2'
      $f['budgetMinPerPerson'] = '1500000'; $f['budgetPerPerson'] = '2500000'; $f['travelStyle'] = 'BALANCED'
      $r = Timed 'POST' '/itineraries/ai-generate' $f
      $r.body = ''; [void]$rows.Add($r); continue
    }
    $r = Timed 'GET' $path $null; $r.body = ''; [void]$rows.Add($r)
  }
  return $rows
}

$accountsEmail = $Accounts | % { "vietmate.contact+$_@gmail.com" }
$started = Get-Date
Write-Host "VietMate perf-test: profile $Profile, $BaseUrl, limit $limitMs ms"
if ($Profile -eq 'ai') {
  Write-Host "AI profile: $Requests requests one after another with $($accountsEmail[0]) (10 AI coins each)."
  $all = & $worker 1 $BaseUrl $accountsEmail[0] $Password 'ai' $Requests $destinations
} else {
  Write-Host "$Users users at the same time, $RequestsPerUser requests each."
  $pool = [RunspaceFactory]::CreateRunspacePool(1, $Users); $pool.Open()
  $jobs = @()
  for ($u = 1; $u -le $Users; $u++) {
    $ps = [PowerShell]::Create(); $ps.RunspacePool = $pool
    [void]$ps.AddScript($worker).AddArgument($u).AddArgument($BaseUrl).AddArgument($accountsEmail[($u - 1) % $accountsEmail.Count]).AddArgument($Password).AddArgument($Profile).AddArgument($RequestsPerUser).AddArgument($destinations)
    $jobs += [pscustomobject]@{ ps = $ps; handle = $ps.BeginInvoke() }
  }
  $all = foreach ($j in $jobs) { $j.ps.EndInvoke($j.handle); $j.ps.Dispose() }
  $pool.Close()
}
$all = @($all | ? { $_ })
$stamp = Get-Date -Format 'yyyyMMdd-HHmmss'
$csv = Join-Path $OutDir "perf-$Profile-$stamp.csv"
$all | Select-Object user, method, path, final, status, ms, error | Export-Csv $csv -NoTypeInformation -Encoding UTF8

$failedSignIn = @($all | ? { $_.error -eq 'SIGN-IN FAILED' })
$timed = @($all | ? { $_.error -ne 'SIGN-IN FAILED' })
$errors = @($timed | ? { $_.error -or $_.status -ge 400 -or ($_.final -like '/sign-in*') })
$sorted = @($timed | % { $_.ms } | Sort-Object)
function Pct($p) { if ($sorted.Count -eq 0) { return 0 }; $i = [Math]::Ceiling($p / 100.0 * $sorted.Count) - 1; return $sorted[[Math]::Max(0, $i)] }
$within = @($sorted | ? { $_ -le $limitMs }).Count
$p95 = Pct 95
$pass = ($sorted.Count -gt 0) -and ($p95 -le $limitMs) -and ($errors.Count -eq 0) -and ($failedSignIn.Count -eq 0)
$summary = [ordered]@{
  profile = $Profile; started = $started.ToString('dd/MM/yyyy HH:mm:ss'); baseUrl = $BaseUrl
  users = $(if ($Profile -eq 'ai') { 1 } else { $Users }); requests = $sorted.Count; signInFailures = $failedSignIn.Count; errors = $errors.Count
  minMs = $(if ($sorted.Count) { $sorted[0] } else { 0 }); p50Ms = (Pct 50); p95Ms = $p95; maxMs = $(if ($sorted.Count) { $sorted[-1] } else { 0 })
  withinLimit = ('{0} of {1} ({2:N1} %)' -f $within, $sorted.Count, $(if ($sorted.Count) { 100.0 * $within / $sorted.Count } else { 0 }))
  limitMs = $limitMs; result = $(if ($pass) { 'PASS' } else { 'FAIL' }); csv = $csv
}
$summary.GetEnumerator() | % { '{0,-15} {1}' -f $_.Key, $_.Value }
$summary | ConvertTo-Json | Set-Content (Join-Path $OutDir "perf-$Profile-$stamp-summary.json") -Encoding UTF8
if ($errors.Count) { Write-Host 'First errors:'; $errors | Select-Object -First 5 | % { "  $($_.status) $($_.path) $($_.error)" } }
