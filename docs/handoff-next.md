# Handoff — fase 4 + 5 (startpunt voor een nieuwe sessie)

> **Doel**: een volgende sessie (of mens) pakt hier fase 4 (recipe-service) en
> fase 5 (menu + shopping-list + notification + gateway) zonder contextverlies op.
> Lees dit bestand + `docs/handoff-fase4.md` (slice-detail) + `AGENTS.md` (§8
> valkuilen!) vóórdat je codeert.

## Waar staat het project?

| Fase | Status | Tests |
|---|---|---|
| 1. Scaffold | ✅ afgerond | CI-groen |
| 2. auth-service | ✅ afgerond | 78 |
| 3. inventory-service | ✅ afgerond (compose + e2e bewezen) | 126 |
| 4. recipe-service | ✅ afgerond (compose + e2e bewezen: 25 seed-recepten via gateway; commit `1a79156`) | 120 |
| 5. menu + shopping-list + notification + gateway | ✅ afgerond (compose + e2e bewezen, commit `b8463f9` + week-start-fix `d5c2efd`) | — |
| 6. Polish | 🟡 gestart — 6a security-review + 6b demo-script af; 6c readiness, 6d docs, 6e afsluiting open | — |

## Wat is er al klaar voor fase 4 (recipe-service)?

- **Domein** (4a): immutable `Recipe` (scope-overgangen submit/approve/reject +
  admin-update beperkt tot GLOBAL + fork met aiGenerated-herkomst),
  `RecipeIngredient`, `Rating`, `RatingSummary`; repository-ports.
- **Persistentie** (4b): Flyway `V1__init_recipe.sql` (recipes/
  recipe_ingredients/recipe_tags/ratings, MySQL 8.4), JPA-entities + adapters,
  Testcontainers MySQL (`MySqlTestSupport`), ArchUnit. Tenant-isolatie met
  negative cases.
- **Security** (4c): `SecurityConfig` (RS256-decode, ROLE_ADMIN, **`/error`
  permitAll** — §8.44), `HouseholdContextFilter`, `InternalSecretFilter`,
  `ApiExceptionAdvice` (RFC-7807).
- **WebClient-fundering** (4c, gebruikersbeslissing): `WebClientConfig` met
  singleton `inventoryWebClient` + `WebClientConfigTest`. **Patroon is verplicht
  voor élke service-tot-service call** (AGENTS §8.47, detail in
  handoff-fase4.md "WebClient-fundering"). Fase 5 volgt hetzelfde.

## Wat moet er nog in fase 4? (slice-ordening, detail in handoff-fase4.md)

| Slice | Leverbaar | Status |
|---|---|---|
| 4d | Recepten-API: GET list/detail (incl. rating-gemiddelde), POST handmatig (HOUSEHOLD), submit-for-review, fork. SecurityFilterChainTest-404-ankers → 200 (§8.38) | ✅ |
| 4e | Ratings: POST `/api/recipes/{id}/ratings` (score 1-5 + comment). Beslissen: upsert per huishouden vs. meerdere ratings (spec zwijgt) | ✅ (upsert per huishouden — default V1) |
| 4f | Available + generate: `GET /api/recipes/available` (rule-based, **gebruikt `inventoryWebClient`** → inventory `/internal/items`) + `POST /api/recipes/generate` (LlmClient-port + stub; zonder LLM → bestaand beste recept, §5.3) | ✅ (defaults V2/V3/V4 uitgevoerd; + allergeen-veld/route in inventory) |
| 4g | Admin: `/admin/submissions/recipes` (list/approve/reject) + `/admin/recipes` (POST/PUT) + **gateway-route vóór inventory-admin** (§8.22/#37) | ✅ (default V5: geen aggregaat; recipe-admin-route vóór inventory-admin) |
| 4h | Interne API's: `GET /internal/recipes?ids=…` + `/internal/recipes/search?ingredients=…` + secret-guard | ✅ |
| 4i | Catalogus-cache laag 2: Caffeine TTL 300s + invalidatie op mutaties (patroon inventory 3i) | ✅ |
| 4j | Seeds: 25 GLOBAL recepten (eigen set, default V6 — TheMealDB afgezworen conform 3j) + runner + attribution | ✅ |
| 4k | Fase-afsluiting: mvn verify, compose + e2e, ai-use.md, AGENTS §8 | ✅ |

## Wat moet er in fase 5? (spec §9)

1. **menu-service** (8083): rule-based engine + `LlmClient`-port (OpenAI-compatibel)
   + fallback (spec §5.1/§5.2); **WebClientConfig** met auth/recipe/inventory-clients;
   `POST /api/menus/generate` (presentMemberIds/presentDependentIds per request).
2. **shopping-list-service** (8085): generate-from-menu − voorraad; SSE-stream
   (`LIST_ITEM_ADDED/UPDATED/REMOVED`, `LIST_COMPLETED`); **WebClientConfig** met
   recipe/inventory-clients.
3. **notification-service** (8086): stateless; SMTP → Mailpit (dev); QR voor
   invites; expiring/submission/invite-mails. Geen WebClient nodig.
4. **Gateway** (fase-5-deel): **JWT-GlobalFilter + header-injectie** (hybride
   trust-model, zie "JWT-architectuurbeslissing" hieronder) + rate limiting (nu nog
   scaffold), `/admin/**`-ADMIN-claim-check (claims uit headers i.p.v. JWT-decode),
   client-caches laag 1.
5. **JWT-trust-retrofit** (fase 5, slice 0): auth/inventory/recipe ombouwen van
   RS256-decode naar secret-guard + header-claims (zie "JWT-architectuurbeslissing"
   hierboven); compose-poorten internal houden.
6. **Full-stack-e2e**: invite → QR-accept → item → menu → lijst → SSE (demo-script,
   fase 6 polijst het).

## Beslissingen die al genomen zijn (niet heroverwegen)

- **JWT-trust = hybride gateway-model** (gebruikersbeslissing dec 2026, spec §10):
  de gateway valideert RS256 + expiry één keer en injecteert claims als headers
  (`X-User-Id`, `X-Household-Id`, `X-Role`) + `X-Gateway-Secret` (shared secret).
  Services trusten de headers, verifiëren de gateway via de secret-header en
  decoderen het JWT zelf **niet** meer. Zie "JWT-architectuurbeslissing" hieronder.
- **Voorraad-integratie recipe**: echte HTTP-client naar inventory
  `/internal/items` (geen port+stub) — gebruikersbeslissing.
- **Recept-detail toont rating-gemiddelde** + aantal — gebruikersbeslissing.
- **WebClient-singleton-patroon** verplicht (zie hierboven) — gebruikersbeslissing.
- **Admin-update (`update(...)`)** bestaat, beperkt tot GLOBAL; het
  eigen-huishouden-edit-pad (PUT /api/recipes/{id}) staat níét in de spec →
  bewust niet gebouwd (YAGNI).
- **Tags** = genormaliseerde uppercase-strings (geen enum).
- **Stack**: Boot 4.1.x, Cloud 2025.1, Java 21, Testcontainers 1.21.4, spotless
  google-java-format. Geen `latest`-images. Flyway-migraties (ddl-auto validate).

## JWT-architectuurbeslissing (hybride gateway-model — fase 5, met retrofit)

**Het model** (spec §4.7 + §10 "JWT-trust"):

1. **Gateway** (fase 5): GlobalFilter valideert bearer-token (RS256, public key
   uit env) + expiry → per request headers `X-User-Id` (sub), `X-Household-Id`
   (hh-claim), `X-Role` (role-claim) + `X-Gateway-Secret` (shared secret, eigen
   property `gateway.secret` / env `GATEWAY_SHARED_SECRET`). Geen token meer
   doorstuurt (of bewust wel doorsturen voor audit-logs — keuze bij implementatie;
   aanbeveling: doorsturen als `X-Original-Auth` is nutteloos → niet doen).
2. **Services**: vervangen de RS256-decode door een goedkope
   `GatewaySecretFilter` (patroon `InternalSecretFilter`: secret-ontbreekt/verkeerd
   → 401/404, fail-closed) + een `GatewayClaimsFilter`/resolver die
   `X-User-Id`/`X-Household-Id`/`X-Role` uitleest en de SecurityContext vult
   (userId-UUID, ROLE_-authorities, household-id). De huidige
   `HouseholdContextFilter`-logica (header ↔ hh-claim) vervalt: de gateway heeft
   de hh al gevalideerd tegen het token — services lezen de header als feit.
3. **Hardening**: compose-poorten van de 6 services + gateway **niet** naar de
   host mapen (alleen het compose-interne netwerk); uitzondering: dev-debuggen
   kan tijdelijk poorten mapen, maar de security-review (fase 6) checkt dit.
   Alternatief als poort-mapping blijft: alleen `127.0.0.1:` binden.

**Waarom C en niet A/B** (afweging, voor de security-reviewfase 6):
- A (services verifiëren zelf) = defense-in-depth, maar sleutels verspreid over
  6 services en zware security-tests (RS256-signen in elke test).
- B (pure header-trust) = simplest, maar spoofing-bypass zodra één poort per
  ongeluk public is.
- C = lichte services + tests-van-headers + secret-header kost een aanvaller nog
  een secret; past in het bestaande `X-Internal-Secret`-patroon.

**Retrofit-impact (fase 5, per service — één commit per service of per groep)**:
- `api-gateway`: JWT-GlobalFilter + header-injectie + rate limiting (stond al
  gepland voor fase 5).
- `auth-service`, `inventory-service`, `recipe-service`: security-config herschrijven
  (decode weg → secret-guard + claims-resolver), security-tests aanpassen
  (tokens-signen vervangen door headerszetten — veel goedkoper; de
  TestTokens/RS256-boilerplate kan blijven staan voor de gateway-eigen tests).
- Nieuwe services in fase 5 (menu, shopping-list) bouwen direct op het nieuwe model.
- **Volgorde-advisie**: dit is een doorsnijdende wijziging — doe dit vóór of
  direct na fase 4k (recipe af), zodat je niet twee keer per service hoeft te
  migreren. Concreet: fase 4d–4k afwerken op het huidige model (de tests zijn er
  al), dan één "fase 5-slice 0: JWT-trust-retrofit" vóór de nieuwe services.

## Werkwijze (verbatim uit AGENTS.md §5 — niet overslaan)

1. Context-first: `AGENTS.md` + de relevante spec-sectie + de juiste handoff.
2. Test-first binnen een verticale snede; Testcontainers vanaf de eerste feature.
3. Eén fase/slice = één afsluitbaar resultaat; `mvn verify` vóór commit.
4. **VERPLICHT**: `docs/ai-use.md` + `AGENTS.md` §8 (nieuwe valkuilen) vóór de
   fase-commit. De commit bevat code + ai-use + AGENTS.
5. Fase-afsluiting: check AGENTS.md §10 (verify groen, compose, docs, commit,
   kort rapporteren).

## Startcommando's (PS, JDK 21 vereist — §8.23)

```powershell
$env:JAVA_HOME="C:\Program Files\Eclipse Adoptium\jdk-21.0.13.10002-hotspot"
.\mvnw.cmd -q -pl recipe-service test          # module-testen
.\mvnw.cmd -q verify                            # volledige reactor
.\mvnw.cmd -q spotless:apply                    # formatteren vóór commit
docker compose up -d --build                    # hele stack
```

## Actuele staat — fase 5, slice 0: JWT-trust-retrofit (NOT gecommit, dec 2026)

Werkboom na fase-4-commit `1a79156`. slice 0 ombouwt auth/inventory van RS256-decode naar
gateway-headers + `X-Gateway-Secret`-guard (hybride model, zie "JWT-architectuurbeslissing").

**Wat er al ligt (uncommitted):**

- **inventory-service** (herkommings-route ≈ af):
  - RS256-decode verwijderd (`inventory.jwt.public-key-pem` weg → `inventory.gateway.secret`);
    `HouseholdContextFilter` + `RsaPublicKeyParsingTest` verwijderd.
  - Nieuw: `GatewayClaimsFilter` (headers → SecurityContext, fail-closed op secret).
  - Controllers (`CatalogController`, `ItemController`, `WasteController`) lezen
    `X-Household-Id`-header i.p.v. hh-claim-uit-JWT.
  - `SecurityConfig`: `GatewayClaimsFilter` zit INSIDE de chain via
    `addFilterBefore(..., AnonymousAuthenticationFilter.class)` — de fix voor het
    Security-7-probleem hieronder. **Nog niet gebuild/getest**: verifiëren met
    `.\mvnw.cmd -q -pl inventory-service test` (CatalogApiTest deels herschreven).
- **auth-service** (deels):
  - Nieuw: `GatewayClaimsFilter`, `InternalSecretFilter`, `InternalDietProfilesController` +
    `DietProfilesUseCases` (V16: `GET /internal/households/{id}/diet-profiles`), tests groen (83).
  - ⚠️ `SecurityConfig` registreert `GatewayClaimsFilter` nog via **FilterRegistrationBean**
    (order -101) → **dezelfde addFilterBefore-fix toepassen** als inventory.
  - `spring-webflux`-dependency toegevoegd (invite-mail-client, fase 5 — nog niet gebouwd).
- **Valkuil 1 (opgelost, gemeten)**: Security 7's `SecurityContextHolderFilter` laadt aan het
  begin van de chain een verse (lege, stateless) context; een authenticatie die een BUITEN-de-
  chain-filter (FilterRegistrationBean) zette werd stilzwijgend overschreven → 403 ondanks
  geldige headers. Fix: filter in de chain zetten via
  `addFilterBefore(..., AnonymousAuthenticationFilter.class)`.
- **Valkuil 2 (opgelost, gemeten — §8.44-variant)**: zonder `oauth2ResourceServer`-config is
  Security 7's default-entry-point een 403 → anonieme requests kregen 403 i.p.v. 401. Fix:
  expliciete `HttpStatusEntryPoint(401)` via `.exceptionHandling(...)`.
- **Valkuil 3 (opgelost, gemeten — §8.44-variant, subtieler)**: de 403 van
  `AccessDeniedHandlerImpl` komt via `sendError` → forward naar `/error`; de chain draait op de
  ERROR-dispatch opnieuw maar `GatewayClaimsFilter` (OncePerRequestFilter) slaat die over →
  anonieme `/error`-dispatch → entry-point-401 **overschreef de oorspronkelijke 403**
  (symptoom: USER-op-/admin/** gaf 401 i.p.v. 403, terwijl de filter-de-log aantoonde dat de
  authenticatie WEL gezet was). Fix: `.requestMatchers("/error").permitAll()` (zelfde fix als
  recipe slice 4c, §8.44 — maar dan in een chain zonder resource-server).
- **Inventory-tests gemigreerd** (header-model, helper `GatewayHeaders`): ItemApiTest,
  AdminApiTest, WasteApiTest, SecurityFilterChainTest, InternalItemApiTest,
  InternalProductApiTest; `TestTokens` + `RsaPublicKeyParsingTest` verwijderd;
  test-yml: `inventory.jwt.public-key-pem` weg. Nieuwe wire-codes voor
  household-header-problemen: `household-context-required`/`-invalid` (400).
- **Inventory: 123 tests groen** (dec 2026). Auth: chain-fix + `/internal/**` permitAll
  toegepast (test-run loopt).
- **recipe-service**: nog op het RS256-model — retrofit nog te doen (na inventory/auth bewezen).
- **api-gateway**: JWT-GlobalFilter + header-injectie + header-stripping (V8) nog niet gebouwd;
  zolang die er niet is is het nieuwe model end-to-end niet testbaar (services accepteren
  headers alleen met geldige `X-Gateway-Secret`).

**Volgorde vanaf hier** (docs/open-questions-fase4-5.md — defaults doorlopen met gebruiker,
dec 2026; alle fase-5-defaults bevestigd, behoudens V1-override hieronder):
1. inventory-test verifiëren (addFilterBefore-fix) → auth aan dezelfde fix → recipe-retrofit.
2. **V1-override (gebruiker, dec 2026)**: recipe-service ratings van upsert-per-huishouden
   verbouwen naar **meerdere ratings toegestaan, gemiddeld over alle rijen** — kleine refactor
   (geen migratie; zie open-questions-fase4-5.md V1), eigen commit.
3. Gateway: JWT-GlobalFilter + strip/inject + rate limiting (V8/V9).
4. Nieuwe services: menu (V15-port-per-service/V17), shopping-list (V13/V14), notification
   (V11/V12) — direct op het header-model.
5. Compose-poorten op 127.0.0.1 (V10) + full-stack-e2e.

**Vóór de slice-0-commit verplicht**: ai-use.md + AGENTS §8 bijwerken (§5.6/§10) — de
SecurityContextHolderFilter-valkuil hierboven is §8-materiaal.
