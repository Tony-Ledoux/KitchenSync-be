# Security-review — fase 6 (dec 2026)

> Systematische review van de security-laag na fase 5 (JWT-trust-retrofit + nieuwe services).
> Scope: api-gateway, de 6 services, docker-compose, secrets, dependency-policy.
> Resultaat: **1 échte bug gevonden + gefixt** (auth `/error`-matcher), verder schoon.

## 1. Auth-model (hybride gateway-model, spec §10)

De gateway (`JwtAuthGlobalFilter`) is de ENIGE plek die het RS256-access-token valideert
(signatuur + expiry) en stuurt de claims daarna door als headers:

- `X-User-Id` (sub), `X-Household-Id` (hh-claim), `X-Role` (role-claim)
- `X-Gateway-Secret` (shared secret, env `GATEWAY_SHARED_SECRET`)

Services trusten die headers + secret-guard (`GatewayClaimsFilter`, fail-closed) en decoderen
zelf **geen** JWT meer. Bevestigd per service (code + tests):

| Service | Chain | Secret-guard | Test-bewijs |
|---|---|---|---|
| auth | ✅ (issuer, geen decode — §8.56) | GatewayClaimsFilter + InternalSecretFilter | GatewayAuthFlowTest (9), GatewayClaimsFilterTest (3) |
| inventory | ✅ | GatewayClaimsFilter + InternalSecretFilter | SecurityFilterChainTest (10) |
| recipe | ✅ | GatewayClaimsFilter + InternalSecretFilter | SecurityFilterChainTest |
| menu | ✅ | GatewayClaimsFilter + InternalSecretFilter | SecurityFilterChainTest (8) — **nieuw, fase 6** |
| shopping-list | ✅ | GatewayClaimsFilter + InternalSecretFilter | SecurityFilterChainTest (7) — **nieuw, fase 6** |
| notification | geen chain nodig (stateless, geen user-context) | InternalSecretFilter (fail-closed: alles 404) | InternalEmailApiTest (8) |

## 2. Bevindingen

### 2.1 GEVONDEN + GEFIXT: auth-service miste `/error`-permitAll (403 werd 401)

`GatewayAuthFlowTest.userOnAdminPathIs403` (nieuw, fase 6) faalde: USER op `/admin/users`
kreeg **401** i.p.v. **403**. Oorzaak — precies het §8.52-patroon, maar dan in auth-service:

1. `AccessDeniedHandlerImpl` stuurt de 403 via `sendError` → forward naar `/error`;
2. de chain draait op de ERROR-dispatch opnieuw, maar `/error` was **niet** permitAll in auth
   (wel in inventory/recipe/menu/shopping-list — auth was de uitzondering);
3. anonieme `/error`-dispatch → entry-point-401 **overschreef** de oorspronkelijke 403.

Impact: functioneel nog steeds "geblokkeerd" (wel 401 i.p.v. 403 — semantisch fout; clients
reageren anders op een auth-fout dan op een permissie-fout). Fix: `.requestMatchers("/error")
.permitAll()` in auth `SecurityConfig` (na de `/internal/**`-matcher). Test nu groen.

Lessie (→ AGENTS §8.62): **de `/error`-permitAll hoort in ELKE chain** — een service die als
uitzondering zonder matcher zit, is de bug. De bestaande §8.52-notitie ("ook in een chain zónder
resource-server") dekte dit niet expliciet af voor auth ná de issuer-retrofit.

### 2.1-bis GEVONDEN + GEFIXT (stack-test, na 6a): seed-admin + auth-admin-route

Twee bugs die de statische review niet zag maar de **stack-test** wel (gezien in de
compose-draai na de 6a-commit):

1. **Seed-admin werd al sinds fase 2 niet aangemaakt** (§8.63): de `SeedAdminRunner` leest
   `auth.admin.email`/`auth.admin.password`, maar die keys stonden niet in de auth-
   application.yml → `ADMIN_EMAIL`/`ADMIN_PASSWORD` uit compose werden stilzwijgend
   genegeerd (log: "Geen admin-seed geconfigureerd"). De admin-promotie-flow was daardoor
   onbereikbaar. Fix: `auth.admin.*`-mapping in de yml.
2. **Auth-AdminController had geen gateway-route** (§8.64): `/admin/users` viel buiten alle
   predicates (`/admin/**` → inventory-admin → 404). Fix: aparte `auth-admin`-route
   (`Path=/admin/users/**`) vóór inventory-admin + GatewayRouteTest-dekking.

Beide zaten in config (yml/compose), niet in code. End-to-end naverifieerd: USER op
`/admin/**` → 403, USER → ADMIN-promotie via `/admin/users/{id}/role` → 200, invite + QR +
accept-flow groen.

### 2.2 Schoon (geen bevindingen)

- **Header-spoofing dicht** (V8): de gateway stript `X-User-Id`/`X-Household-Id`/`X-Role`/
  `X-Gateway-Secret` van ELKE inkomende request (ook op open poorten) vóór injectie
  (`JwtAuthGlobalFilter.stripIdentityHeaders` + `injectClaims`). Externe requests kunnen dus
  geen identiteit "medegeven".
- **Fail-closed overal**: geen gateway-secret → geen authenticatie uit headers (chain beslist:
  401); geen internal-secret → `/internal/**` geeft 404 (notification + alle services);
  gateway zonder public key → 500 `gateway-misconfigured` (nooit doorlaten).
- **Poort-blootlegging (V10)**: alle 6 service-poorten + 3 DB's + Mailpit binden op
  `127.0.0.1:` in compose; alleen de gateway (8084) is op de host zichtbaar. De
  spoofing-bypass ("service direct aanroepen met eigen headers") is damit dicht zolang de
  host-firewall de 127.0.0.1-bind respecteert — op een dev-machine is dat aanvaardbaar;
  een productie-deployment zou alles fully-internal moeten maken (bewuste dev-keuze, V10).
- **Rate limiting (V9)**: in-memory token buckets per IP (Caffeine), limieten conform
  spec §4.7 (100/min `/api/**`, 10/min `/auth/login`, 30/min `/admin/**`), 429 + Retry-After.
  Eén gateway-instantie = voldoende (dev/school); schaal-out vereist Redis (bewust uitgesloten).
- **Tenant-isolatie**: ArchUnit-regel 4 + per-repository isolatietests met negative cases
  (fase 2–5); geen bevindingen.
- **Secrets**: dev-defaults (`dev-gateway-secret`, `dev-internal-secret`, DB-wachtwoorden)
  staan in compose met NOOIT-in-prod-commentaar; `.env.example` documenteert de override-kanaal;
  `*.env`/`*.pem` in `.gitignore` (het dev-keypair is niet gecommit — alleen de generator).
- **Open poorten** conform spec §4.1: register/login/refresh/logout/invite-accept +
  `/internal/**` (secret-guard) + docs/actuator-health. Geen onverwachte open paden.
- **Dockerfiles**: multi-stage (jdk-build → jre-runtime), gepinde base-images, geen
  `latest`. Bewuste beperking: containers draaien als root — voor een dev/school-stack
  aanvaardbaar; productie zou een non-root USER + read-only FS moeten toevoegen (notitie,
  geen blocker voor deze oplevering).

## 3. Dependency-hygiëne

- Beleid: [`docs/dependency-policy.md`](dependency-policy.md) (Dependabot wekelijks,
  kwartaal-review, stack-bumps handmatig).
- Alle images gepind (postgres:18, mysql:8.4, mongo:8.0, mailpit v1.27, temurin 21).
- Geen `latest`, geen handmatig gepinde Lombok (Boot-BOM + expliciete
  annotationProcessorPaths — AGENTS §6).

## 4. Rest-risico's (eerlijk)

1. **Dev-secrets in compose**: wie de repo + Docker-daemon heeft, kent de secrets. Acceptabel
   voor dev; productie vereist echte secrets via env/secret-store (SECURITY.md).
2. **Root in containers**: zie §2.2 — dev-keuze.
3. **Rate-limit buckets zijn per gateway-instantie**: bij schaling (2+ instanties) wordt de
   limiet effectief n×. Dev-keuze (V9); Redis is de scalability-route.
4. **Refresh-token-rotatie** is server-side geïmplementeerd (auth) maar niet apart
   security-getest buiten de TokenFlowTest (single-use + sweep). Bewust: dekkingsgraad is
   voldoende voor het school-domein.
