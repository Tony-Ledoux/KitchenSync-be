# Project-documentatie — KitchenSync back-end

> Dit bestand bundelt (fase 6-eindafsluiting, dec 2026) de eerder losstaande documenten
> `dependency-policy.md`, `seed-attribution.md`, `security-review-fase6.md`,
> `beperking-8.29.md` en de handoff-/open-questions-reeksen. De drie(bron)-documenten
> blijven los staan: [`kitchen-sync-spec.md`](kitchen-sync-spec.md) (gedrag + architectuur),
> [`ai-use.md`](ai-use.md) (agentic-AI-verhaal per fase) en
> [`ubiquitous-language.md`](ubiquitous-language.md) (domeintermen).

## 1. Dependency-beleid

Dependabot kijkt wekelijks naar verouderde dependencies en opent PR's.
Configuratie: `.github/dependabot.yml`.

Beleid (spec §11.3):

- **Kwartaal-review**: `./mvnw versions:display-dependency-updates`
- **Stack-bumps** (Boot/Cloud/Java) gebeuren bewust en handmatig, nooit via
  Dependabot-PR alleen — volg de Spring support-mapping (spec §11.1).
- **Lombok**: altijd via de Boot-BOM; nooit handmatig pinnen (AGENTS.md §6).
- **Images**: altijd gepind op major.minor (`postgres:18`, `mysql:8.4`, `mongo:8.0`,
  `mailpit v1.27`, `temurin 21`) — nooit `latest` (AGENTS §8.4).
- **Node-tooling**: `package.json` + `package-lock.json` pinnen de build-tooling
  (o.a. `@kodus/agent-readiness` voor de readiness-meting).

## 2. Seed-data: herkomst + licenties

Conform AGENTS §7-commando's en de opdracht-eis "dat bronnen + licenties": dit
document legt vast welke seed-data is gegenereerd en waarom er geen licentie-vragen zijn.

### 2.1 GLOBAL catalogus-producten (inventory-service)

| Item | Bron | Licentie |
|---|---|---|
| `inventory-service/src/main/resources/seed/global-products.json` (90 producten) | **Eigen gegenereerde set** (`tools/seed-generator/generate.mjs`) | Eigen werk — geen externe licentie |

- **Herkomst**: realistische NL-supermarktproducten (zuivel, vlees, vis, groente, fruit,
  brood, dranken, conserven, snacks, bevroren, sauzen/kruiden, eieren/ontbijt), met
  **echte EAN-13-checkdigits** (mod-10 berekend uit een 871-prefix — NL-landcode).
- **Geen externe databron** (geen Open Food Facts e.d.): de gebruiker koos in de
  vraagronde (slice 3j) bewust een eigen set om licentie-/gebruiksvoorbehouden te
  vermijden. Productnamen/beschrijven zijn generiek en niet-merkgerecht.
- **EAN's**: 871-prefix + oplopende 12-cijfer-prefix + berekende checkdigit. Dit zijn
  **niet-gereserveerde, fictieve** EAN's; ze dienen uitsluitend als realistische testdata.
  Voor productie zou een echte GS1-toewijzing nodig zijn.
- **Regenereren**: `node tools/seed-generator/generate.mjs` (schrijft het JSON-bestand;
  ASCII-only, `node --check` gecontroleerd — AGENTS §8.20).
- **Laden**: `SeedProductRunner` (inventory-service) bij opstarten, idempotent via
  `findGlobalByEan13`; default UIT (`inventory.seed.enabled=false`), compose zet
  `SEED_PRODUCTS=true`.

### 2.2 GLOBAL recepten-seeds (recipe-service)

| Item | Bron | Licentie |
|---|---|---|
| `recipe-service/src/main/resources/seed/global-recipes.json` (25 recepten) | **Eigen gegenereerde set** (`tools/seed-generator/generate-recipes.mjs`) | Eigen werk — geen externe licentie |

- **Herkomst**: 25 realistische NL-gezinsrecepten (pasta, soep, oven, vis, ontbijt, salade,
  dessert), elk verwijzend naar **EAN's uit de product-seed** (eveneens eigen werk).
  `RecipeIngredient` eist 13-cijferige EAN's; de available-scoring en het
  allergeen-filter werken op diezelfde EAN's.
- **Geen TheMealDB** (ondanks de eerdere spec-tekst "TheMealDB-afgeleid"): de gebruiker
  koos bewust een **eigen product-set** om licentie-/gebruiksvoorbehouden te vermijden;
  recepten volgen dat precedent (default V6 — zie [`ai-use.md`](ai-use.md)).
- **Deterministisch**: naam→EAN-mapping uit de product-seed; sanity-checks (unieke naam,
  servings ≥ 1, ≥ 1 ingredient, geen dubbele EAN per recept).
- **Regenereren**: `node tools/seed-generator/generate-recipes.mjs`.
- **Laden**: `SeedRecipeRunner` (recipe-service) bij opstarten, idempotent via
  naam-check (case-insensitive); default UIT (`recipe.seed.enabled=false`), compose zet
  `SEED_RECIPES=true`.

### 2.3 Overige seeds

- `auth-service` seed-admin (`SeedAdminRunner`): e-mail/wachtwoord uit env
  (`ADMIN_EMAIL`/`ADMIN_PASSWORD`) — geen data-licentie.
- Testdata in tests is verzonnen en hoort niet bij de seeds.

## 3. Security-review — fase 6 (dec 2026)

> Systematische review van de security-laag na fase 5 (JWT-trust-retrofit + nieuwe services).
> Scope: api-gateway, de 6 services, docker-compose, secrets, dependency-policy.
> Resultaat: **3 échte bugs gevonden + gefixt**, verder schoon.

### 3.1 Auth-model (hybride gateway-model, spec §10)

De gateway (`JwtAuthGlobalFilter`) is de ENIGE plek die het RS256-access-token valideert
(signatuur + expiry) en stuurt de claims daarna door als headers:

- `X-User-Id` (sub), `X-Household-Id` (hh-claim), `X-Role` (role-claim)
- `X-Gateway-Secret` (shared secret, env `GATEWAY_SHARED_SECRET`)

Services trusten die headers + secret-guard (`GatewayClaimsFilter`, fail-closed) en decoderen
zelf **geen** JWT meer. Bevestigd per service (code + tests):

| Service | Chain | Secret-guard | Test-bewijs |
|---|---|---|---|
| auth | ✅ (issuer, geen decode — §8.56) | GatewayClaimsFilter + InternalSecretFilter | GatewayAuthFlowTest (11), GatewayClaimsFilterTest (3) |
| inventory | ✅ | GatewayClaimsFilter + InternalSecretFilter | SecurityFilterChainTest (10) |
| recipe | ✅ | GatewayClaimsFilter + InternalSecretFilter | SecurityFilterChainTest |
| menu | ✅ | GatewayClaimsFilter + InternalSecretFilter | SecurityFilterChainTest (8) — **nieuw, fase 6** |
| shopping-list | ✅ | GatewayClaimsFilter + InternalSecretFilter | SecurityFilterChainTest (7) — **nieuw, fase 6** |
| notification | geen chain nodig (stateless, geen user-context) | InternalSecretFilter (fail-closed: alles 404) | InternalEmailApiTest (9) |

### 3.2 Bevindingen (gevonden + gefixt)

1. **auth-service miste `/error`-permitAll** (§8.62): USER op `/admin/**` kreeg 401 i.p.v.
   403 (de 403 forwardde naar `/error`, de ERROR-dispatch was anoniem, de entry-point-401
   overschreef de 403). Fix: `.requestMatchers("/error").permitAll()`.
2. **Seed-admin werd al sinds fase 2 niet aangemaakt** (§8.63): `SeedAdminRunner` leest
   `auth.admin.email`/`auth.admin.password` maar die keys stonden niet in de auth-yml →
   compose-env werden stilzwijgend genegeerd. Fix: property-mapping in de yml.
3. **Auth-AdminController had geen gateway-route** (§8.64): `/admin/users` viel buiten alle
   predicates. Fix: aparte `auth-admin`-route vóór inventory-admin + route-test-dekking.

Plus (stack-test, na de review): **gateway + notification-service toonden whitelabel op
unmatched paden** — gefixt met `GatewayErrorConfig` (§8.65) en `NotificationErrorAdvice`
(§8.68); alle paden geven nu RFC-7807 problem+json.

### 3.3 Schoon (geen bevindingen)

- **Header-spoofing dicht** (V8): de gateway stript identiteits-headers van ELKE inkomende
  request vóór injectie.
- **Fail-closed overal**: geen secret → geen authenticatie (401) / `/internal/**` 404;
  gateway zonder public key → 500 (nooit doorlaten).
- **Poort-blootlegging (V10)**: services + DB's + Mailpit binden op `127.0.0.1:`; alleen
  de gateway (8084) is publiek.
- **Rate limiting (V9)**: in-memory token buckets per IP, limieten conform spec §4.7.
- **Tenant-isolatie**: ArchUnit + per-repository isolatietests met negative cases.
- **Secrets**: dev-defaults met NOOIT-in-prod-commentaar; `*.env`/`*.pem` gitignored.
- **Dockerfiles**: multi-stage, gepinde base-images, geen `latest`.

### 3.4 Rest-risico's (eerlijk)

1. **Dev-secrets in compose**: acceptabel voor dev; productie vereist echte secrets via
   env/secret-store (SECURITY.md).
2. **Root in containers**: dev-keuze; productie: non-root USER + read-only FS.
3. **Rate-limit buckets zijn per gateway-instantie**: schaal-out vereist Redis.
4. **Refresh-token-rotatie** niet apart security-getest buiten de TokenFlowTest.

## 4. Bekende beperking §8.29 — Boot 4.1.3 negeert externe property-bronnen voor `spring.data.mongodb.*`

**Gemeten op 2026-12-05** met de inventory-service-image (Boot 4.1.3, Boot 4 Mongo-starter,
mongodb-driver 5.8.1). Dit is het bewijs dat de bug bestaat en wat er wél/niet werkt.

### Symptoom

De app crasht in compose op `auto-index-creation` met `hosts=[localhost:27017]` — de
yml-placeholder-default wint, ook al staan alle externe overrides in de environment.

### Meetresultaten (elke run: `docker run` met de override + driver-log op `hosts=[...]`)

| Kanaal | Override | Resultaat |
|---|---|---|
| yml-default | — | `localhost:27017` (verwacht) |
| `-Dspring.data.mongodb.uri=...` | system property | `localhost:27017` ❌ |
| `--spring.data.mongodb.uri=...` | commandline arg | `localhost:27017` ❌ |
| `SPRING_DATA_MONGODB_URI=...` | relaxed-binding env | `localhost:27017` ❌ |
| `MONGO_URI=...` + yml-placeholder | placeholder via env | `localhost:27017` ❌ |
| `SPRING_APPLICATION_JSON="{...}"` | JSON | `localhost:27017` ❌ |
| `-Dspring.config.location=file:...` | externe ConfigData | `localhost:27017` ❌ |
| `/app/config/application.properties` | externalized config dir | `localhost:27017` ❌ |
| **Testcontainers `@DynamicPropertySource`** | test-override | **WEL gebonden** ✅ |
| **Testcontainers `@TestPropertySource`** | test-override | **WEL gebonden** ✅ |

### Conclusie + workaround

De Mongo-autoconfig leest `spring.data.mongodb.*` alleen uit de **ingebouwde** yml; élke
externe bron wordt genegeerd. In tests werkt de override wél (andere ConfigData-laag).
**Oorzaak nog niet opgelost** (ConfigData-verwerkingsvolgorde van genestte-yml-keys met
placeholders, of een Boot 4.1-regressie).

Workaround (in code, compose-bewezen): `MongoClientUriCustomizer` (adapter.out.persistence)
leest de URI **zelf**: (1) `System.getenv("MONGO_URI")` — het compose-kanaal rechtstreeks;
(2) fallback `environment.getProperty("spring.data.mongodb.uri")` — het Testcontainers-pad.
De customizer moet `@Order(Ordered.LOWEST_PRECEDENCE)` hebben (Boot's eigen customizer heeft
default order 0 — een lagere order wordt overschreven, §8.31). Bewaakt door
`MongoClientUriCustomizerTest`.

## 5. Historische slices en beslissingen

De eerdere werksessie-documenten (`handoff-fase3.md`, `handoff-fase4.md`,
`handoff-next.md`, `open-questions-fase4-5.md`) zijn verouderd: alle fasen (1–6) zijn
afgerond en de slice-state + gebruikersbeslissingen (V1–V18) leven verder in:

- **[`ai-use.md`](ai-use.md)** — per fase: wat de agent deed, welke valkuilen opdeden,
  welke keuzes de gebruiker stuurde (§§7–10.5); de V1–V18-defaults staan verwerkt in
  de gefixte code + §10-verhalen.
- **[`AGENTS.md`](../AGENTS.md) §8** — alle 72 valkuilen/leses (de "feedback-lus").
- **[`kitchen-sync-spec.md`](kitchen-sync-spec.md) §10** — de beslissingslog (archkeuzes).

Startpunten voor een volgende sessie: `README.md` (Quickstart + status), `AGENTS.md`
(conventies + werkwijze) en `docs/api/index.md` (API-docs).
