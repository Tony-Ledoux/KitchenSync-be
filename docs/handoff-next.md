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
| 4. recipe-service | 🔶 gestart: slices 4a–4g afgerond (109 tests), 4h–4k open | 109 |
| 5. menu + shopping-list + notification + gateway | ⬜ nog niet gestart | — |
| 6. Polish | ⬜ | — |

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
| 4h | Interne API's: `GET /internal/recipes?ids=…` + `/internal/recipes/search?ingredients=…` + secret-guard | open |
| 4i | Catalogus-cache laag 2: Caffeine TTL 300s + invalidatie op mutaties (patroon inventory 3i) | open |
| 4j | Seeds: 20-30 GLOBAL recepten (TheMealDB-afgeleid + `ingredient-mapping.json` → EAN's) + runner + attribution | open |
| 4k | Fase-afsluiting: mvn verify, compose + e2e, ai-use.md, AGENTS §8 | open |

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

## Openstaande vraag (voor de gebruiker, bij 4e)

**Ratings-semantiek**: één rating per huishouden per recept (upsert) of meerdere
ratings toegestaan (gemiddeld)? De spec (§3.4) zegt alleen "ratings (id,
recipe_id, household_id, score, comment)". Het schema laat meerdere toe; de
use-case moet kiezen. Advies: **upsert per huishouden** (één stem per huishouden,
consistenter met "het huishouden beoordeelt").
