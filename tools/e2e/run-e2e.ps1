# KitchenSync full-stack e2e (fase 5 + 6b) — demo-script
#
# Flow: register → login → household aanmaken → invite (QR-mail) → QR-accept
# (open poort) → admin-promotie (USER → ADMIN) → product/item (inventory) →
# menu genereren (rule-based) → shopping-lijst genereren (menu − voorraad) →
# SSE-stream + afvinken → Mailpit-controleren → rate-limit.
#
# Vereist: docker compose up -d --build (alle services + mailpit).
# Gebruik: powershell -File tools\e2e\run-e2e.ps1
#
# NB: dit script is bewust expliciet (geen frameworks) — elke stap print wat hij
# doet en faalt luid op de eerste afwijking (exit 1).

$ErrorActionPreference = "Stop"
$Gateway = "http://localhost:8084"
$Mailpit = "http://localhost:8025"
# Seed-admin (compose dev-defaults; override: $env:E2E_ADMIN_EMAIL / E2E_ADMIN_PASSWORD).
if (-not $env:E2E_ADMIN_EMAIL) { $env:E2E_ADMIN_EMAIL = "admin@kitchensync.local" }
if (-not $env:E2E_ADMIN_PASSWORD) { $env:E2E_ADMIN_PASSWORD = "change-me" }
$Failures = @()

function Step($name) { Write-Host "`n=== $name ===" -ForegroundColor Cyan }
function Check($cond, $msg) {
  if ($cond) { Write-Host "  OK: $msg" -ForegroundColor Green }
  else { Write-Host "  FAIL: $msg" -ForegroundColor Red; $script:Failures += $msg }
}

# --- 1. Health van alle services ---
Step "1. Health-checks"
$services = @(
  @{n="gateway";p=8084}, @{n="auth";p=8080}, @{n="inventory";p=8081},
  @{n="recipe";p=8082}, @{n="menu";p=8083}, @{n="shopping";p=8085}, @{n="notification";p=8086}
)
foreach ($s in $services) {
  try {
    $r = Invoke-RestMethod -Uri "http://localhost:$($s.p)/actuator/health" -TimeoutSec 5
    Check ($r.status -eq "UP") "$($s.n) health UP"
  } catch { Check $false "$($s.n) health: $($_.Exception.Message)" }
}

# --- 2. Register + login ---
Step "2. Register + login"
$email = "e2e-$(Get-Random -Maximum 99999)@test.local"
$password = "E2eTest123!"
$regBody = @{email=$email; password=$password; displayName="E2E User"} | ConvertTo-Json
try {
  $reg = Invoke-RestMethod -Uri "$Gateway/auth/register" -Method Post -Body $regBody -ContentType "application/json"
  Check $true "register: $($reg.email)"
} catch { Check $false "register: $($_.Exception.Message)"; exit 1 }

$loginBody = @{email=$email; password=$password} | ConvertTo-Json
$login = Invoke-RestMethod -Uri "$Gateway/auth/login" -Method Post -Body $loginBody -ContentType "application/json"
$token = $login.accessToken
Check ($token.Length -gt 20) "login: access-token ontvangen"
$headers = @{ Authorization = "Bearer $token" }

# --- 3. Huishouden aanmaken (bootstrap) ---
Step "3. Huishouden aanmaken"
$hhBody = @{name="E2E Keuken"} | ConvertTo-Json
try {
  $hh = Invoke-RestMethod -Uri "$Gateway/api/households" -Method Post -Headers $headers -Body $hhBody -ContentType "application/json"
  Check $true "household: $($hh.name) ($($hh.id))"
} catch { Check $false "household: $($_.Exception.Message)"; exit 1 }

# --- 3b. Opnieuw inloggen: verse token MET hh-claim (de gateway stuurt X-Household-Id
# alleen door als het token een hh-claim heeft; vóór hh-aanmaken is die er niet). ---
Step "3b. Re-login met hh-claim"
$login2Body = @{email=$email; password=$password} | ConvertTo-Json
$login2 = Invoke-RestMethod -Uri "$Gateway/auth/login" -Method Post -Body $login2Body -ContentType "application/json"
Check ($login2.householdId -eq $hh.id) "re-login: hh-claim aanwezig ($($login2.householdId))"
$token = $login2.accessToken
$headers = @{ Authorization = "Bearer $token" }

# --- 4. Invite aanmaken (QR-mail → Mailpit) ---
Step "4. Invite + QR-mail"
$inviteEmail = "vriend-$(Get-Random -Maximum 9999)@test.local"
$inviteBody = @{email=$inviteEmail; role="MEMBER"} | ConvertTo-Json
try {
  $invite = Invoke-RestMethod -Uri "$Gateway/api/households/$($hh.id)/invites" -Method Post -Headers $headers -Body $inviteBody -ContentType "application/json"
  Check $true "invite aangemaakt: token $($invite.token.Substring(0,8))…"
} catch { Check $false "invite: $($_.Exception.Message)" }

# Mailpit: invite-mail met QR-bijlage?
Start-Sleep -Seconds 2
try {
  $messages = Invoke-RestMethod -Uri "$Mailpit/api/v1/messages" -TimeoutSec 5
  $inviteMail = $messages.messages | Where-Object { $_.Subject -like "*uitnodiging*" } | Select-Object -First 1
  Check ($null -ne $inviteMail) "Mailpit: invite-mail ontvangen ($($inviteMail.subject))"
  if ($inviteMail) {
    $attachments = $inviteMail.attachments
    Check ($attachments.Count -ge 1) "Mailpit: invite-mail heeft QR-bijlage ($($attachments.Count) stuks)"
  }
} catch { Check $false "Mailpit: $($_.Exception.Message)" }

# --- 4b. QR-accept (open poort /invites/accept — het QR-pad uit de mail) ---
Step "4b. Invite accepteren (QR-flow)"
# NB: de QR-payload verwijst naar {base}/invites/accept?token=… — een GET-pagina in de
# mobile app; de backend-component is POST met token + email + password (account wordt
# aangemaakt indien nieuw). Same-token-tweede-accept moet 409 (single-use).
try {
  $acceptBody = @{token=$invite.token; email=$inviteEmail; password="Welkom08!"; displayName="Vriend"} | ConvertTo-Json
  $accepted = Invoke-RestMethod -Uri "$Gateway/invites/accept" -Method Post -Body $acceptBody -ContentType "application/json"
  Check ($accepted.accessToken.Length -gt 20) "accept: token + lidmaatschap ontvangen (hh $($accepted.householdId))"
  # Tweede accept met hetzelfde token → 409 (invite is single-use).
  try {
    $null = Invoke-RestMethod -Uri "$Gateway/invites/accept" -Method Post -Body $acceptBody -ContentType "application/json"
    Check $false "tweede accept: 2xx (verwacht 409 — invite hoort single-use te zijn)"
  } catch {
    Check ($_.Exception.Response.StatusCode.value__ -eq 409) "tweede accept: 409 (single-use)"
  }
} catch { Check $false "accept: $($_.Exception.Message)" }

# --- 4c. Admin-promotie-flow (seed-admin promoot de e2e-user) ---
Step "4c. Admin-promotie (USER → ADMIN)"
# NB: seed-admin komt uit ADMIN_EMAIL/ADMIN_PASSWORD in compose (dev-defaults);
# sinds de fase-6-stack-test bestaat deze account (property-mapping-fix §8.63).
try {
  $adminLogin = Invoke-RestMethod -Uri "$Gateway/auth/login" -Method Post -Body (@{email=$env:E2E_ADMIN_EMAIL; password=$env:E2E_ADMIN_PASSWORD} | ConvertTo-Json) -ContentType "application/json"
  Check ($adminLogin.accessToken.Length -gt 20) "admin-login: seed-admin ($($env:E2E_ADMIN_EMAIL))"
  $adminHeaders = @{ Authorization = "Bearer $($adminLogin.accessToken)" }
  # USER op /admin/users mag niet (403) — security-bewaking uit de 6a-review.
  try {
    $null = Invoke-RestMethod -Uri "$Gateway/admin/users" -Headers $headers -TimeoutSec 5
    Check $false "USER op /admin/users: 2xx (verwacht 403)"
  } catch {
    Check ($_.Exception.Response.StatusCode.value__ -eq 403) "USER op /admin/users: 403"
  }
  # Promotie: e2e-user opzoeken + ADMIN toekennen.
  $allUsers = Invoke-RestMethod -Uri "$Gateway/admin/users" -Headers $adminHeaders -TimeoutSec 5
  $me = $allUsers | Where-Object { $_.email -eq $email }
  Check ($null -ne $me) "admin-list: e2e-user gevonden ($($me.email), $($me.globalRole))"
  if ($me) {
    $null = Invoke-RestMethod -Uri "$Gateway/admin/users/$($me.id)/role" -Method Post -Headers $adminHeaders -Body (@{role="ADMIN"} | ConvertTo-Json) -ContentType "application/json" -TimeoutSec 5
    $after = (Invoke-RestMethod -Uri "$Gateway/admin/users" -Headers $adminHeaders -TimeoutSec 5) | Where-Object { $_.email -eq $email }
    Check ($after.globalRole -eq "ADMIN") "promotie: $($after.globalRole)"
    # Terugpromoten naar USER: de e2e-flow daarna moet als USER blijven werken.
    $null = Invoke-RestMethod -Uri "$Gateway/admin/users/$($me.id)/role" -Method Post -Headers $adminHeaders -Body (@{role="USER"} | ConvertTo-Json) -ContentType "application/json" -TimeoutSec 5
    Check $true "terugpromotie: USER (demo-state schoon)"
  }
} catch { Check $false "admin-promotie: $($_.Exception.Message)" }

# --- 5. Voorraad-item toevoegen (inventory) ---
Step "5. Item toevoegen (inventory)"
# Zoek een bestaand product in de GLOBAL-catalogus (seeds) of maak een huishouden-product.
# NB: het antwoord is een ProductPage-record met veld `products` (niet `content`).
try {
  $products = Invoke-RestMethod -Uri "$Gateway/api/catalog/products?page=0&size=5" -Headers $headers
  Check ($products.total -ge 1) "catalogus: $($products.total) producten (seeds geladen)"
  $ean = $products.products[0].ean13
} catch {
  Check $false "catalogus ophalen: $($_.Exception.Message)"
  $ean = $null
}
if ($ean) {
  # NB: location is verplicht bij item-create (validateCreate); gebruik de defaultLocation
  # van het product (fallback PANTRY).
  $loc = $products.products[0].defaultLocation
  if (-not $loc) { $loc = "PANTRY" }
  $itemBody = @{productId=$products.products[0].id; quantity=2; unit="stuks"; location=$loc} | ConvertTo-Json
  try {
    $item = Invoke-RestMethod -Uri "$Gateway/api/items" -Method Post -Headers $headers -Body $itemBody -ContentType "application/json"
    Check $true "item: $($item.name) ($($item.quantity) $($item.unit) @ $($item.location))"
  } catch { Check $false "item: $($_.Exception.Message)" }
}

# --- 6. Menu genereren (rule-based via menu-service) ---
Step "6. Menu genereren"
$menuBody = @{engine="rules"} | ConvertTo-Json
try {
  $menu = Invoke-RestMethod -Uri "$Gateway/api/menus/generate" -Method Post -Headers $headers -Body $menuBody -ContentType "application/json"
  Check ($menu.items.Count -ge 1) "menu: $($menu.items.Count) items, engine=$($menu.engine)"
  $menu.items | ForEach-Object { Write-Host "    dag $($_.dayOfWeek): $($_.name)" }
  # NB: menu- en shopping-list-defaults zijn gealigneerd op previousOrSame(MONDAY)
  # (gebruikersbeslissing dec 2026, AGENTS §8.58) — de lijst-stap hieronder gaat
  # daarom ZONDER expliciete weekStart (default-pad end-to-end bewezen).
  Write-Host "    weekStart: $($menu.weekStart)"
} catch {
  Check $false "menu generate: $($_.Exception.Message)"
}

# --- 7. Shopping-lijst genereren (menu − voorraad) ---
Step "7. Shopping-lijst genereren"
try {
  $list = Invoke-RestMethod -Uri "$Gateway/api/shopping-lists/generate" -Method Post -Headers $headers
  Check ($null -ne $list.id) "lijst: $($list.items.Count) items, status=$($list.status)"
  $list.items | ForEach-Object { Write-Host "    $($_.name) [$($_.source)]" }
} catch {
  Check $false "lijst generate: $($_.Exception.Message)"
}

# --- 8. SSE-stream + afvinken (inventory van de lijst) ---
Step "8. SSE + afvinken"
try {
  $list = Invoke-RestMethod -Uri "$Gateway/api/shopping-lists/generate" -Method Post -Headers $headers
  if ($list.items.Count -ge 1) {
    $first = $list.items[0]
    # SSE-luister via curl.exe in een achtergrond-proces (Start-Process — snel opstartend;
    # PS 5.1's HttpWebRequest bleef hangen op de streaming-response en Start-Job's runspace-
    # opstart (~1-3s) racete met de patch). NB: -ArgumentList expandeert GEEN PS-variabelen
    # binnen strings — daarom -EncodedCommand (base64 UTF-16LE) met een opgeloste URL+token.
    $streamUrl = "$Gateway/api/shopping-lists/$($list.id)/stream"
    $outFile = Join-Path $env:TEMP "e2e-sse-$([guid]::NewGuid()).txt"
    $curlCmd = "curl.exe -s -N --max-time 6 '$streamUrl' -H 'Authorization: Bearer $token' -H 'Accept: text/event-stream'"
    $encoded = [Convert]::ToBase64String([Text.Encoding]::Unicode.GetBytes($curlCmd))
    $sseProc = Start-Process powershell.exe -PassThru -NoNewWindow `
      -ArgumentList @("-NoProfile", "-EncodedCommand", $encoded) `
      -RedirectStandardOutput $outFile
    Start-Sleep -Seconds 1
    # Eerste item afvinken → LIST_ITEM_UPDATED + eventueel LIST_COMPLETED.
    $patchBody = @{checkedOff=$true} | ConvertTo-Json
    $null = Invoke-RestMethod -Uri "$Gateway/api/shopping-lists/$($list.id)/items/$($first.id)" -Method Patch -Headers $headers -Body $patchBody -ContentType "application/json"
    $null = $sseProc.WaitForExit(9000)
    $sseOut = if (Test-Path $outFile) { Get-Content $outFile -Raw } else { "" }
    Remove-Item $outFile -ErrorAction SilentlyContinue
    Write-Host "    SSE-output:"; Write-Host ($sseOut | Out-String)
    Check ($sseOut -match "LIST_ITEM") "SSE: LIST_ITEM-event ontvangen"
    # Alles afvinken → LIST_COMPLETED.
    foreach ($it in $list.items) {
      $null = Invoke-RestMethod -Uri "$Gateway/api/shopping-lists/$($list.id)/items/$($it.id)" -Method Patch -Headers $headers -Body $patchBody -ContentType "application/json"
    }
    # Na alle items af: status COMPLETED (de patch hierboven deed dat al bij het laatste item).
    $final = Invoke-RestMethod -Uri "$Gateway/api/shopping-lists/$($list.id)" -Headers $headers
    Check ($final.status -eq "COMPLETED") "lijst status na alles afvinken: $($final.status)"
  } else {
    Write-Host "  (geen items op de lijst — SSE-stap overgeslagen)"
  }
} catch { Check $false "SSE/afvink: $($_.Exception.Message)" }

# --- 9. Rate limiting (V9) — optioneel: 12 snelle login-pogingen → 429 ---
Step "9. Rate limiting (login 10/min)"
$rlHit = $false
for ($i = 0; $i -lt 12; $i++) {
  try {
    $null = Invoke-RestMethod -Uri "$Gateway/auth/login" -Method Post -Body (@{email="x@x.nl";password="y"} | ConvertTo-Json) -ContentType "application/json" -TimeoutSec 5
  } catch {
    if ($_.Exception.Response.StatusCode.value__ -eq 429) { $rlHit = $true; break }
  }
}
Check $rlHit "rate limit: 429 na >10 login-pogingen"

# --- Samenvatting ---
Step "Samenvatting"
if ($Failures.Count -eq 0) {
  Write-Host "E2E GESLAAGD — alle stappen OK" -ForegroundColor Green
  exit 0
} else {
  Write-Host "E2E GEFAALD — $($Failures.Count) fout(en):" -ForegroundColor Red
  $Failures | ForEach-Object { Write-Host "  - $_" }
  exit 1
}
