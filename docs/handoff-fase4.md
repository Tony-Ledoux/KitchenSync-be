# Handoff â€” Fase 4 (recipe-service)

> Live bijgewerkt per afgeronde slice. Doel: een volgende sessie (of mens) kan
> hier zonder contextverlies verder werken. **Laatst bijgewerkt: slice 4c (security)
> + WebClient-fundering afgerond â€” volgende: 4d (recepten-API).**

## State

- **Fase 2 (auth-service) en fase 3 (inventory-service) zijn afgerond** (zie
  `docs/handoff-fase3.md` voor de inventory-state en -patronen).
- **Fase 4 = recipe-service** (spec Â§3.4 datamodellen, Â§4.4 recipe-API, Â§4.2 admin,
  Â§4.7 interne API's, Â§5.3 AI-zonder-LLM, Â§5.4 laag 2 caching). MySQL `recipe_db`,
  poort 8082. Scaffold bestaat al: pom (JPA, mysql-connector, Flyway, Testcontainers
  mysql + junit-jupiter, oauth2-resource-server, spring-webflux-library), smoke-test,
  compose-entry, Dockerfile.
- **Slice 4c + WebClient-fundering zijn afgerond**: security-laag compleet
  (RS256-decode, ROLE_ADMIN, HouseholdContextFilter, InternalSecretFilter, RFC-7807)
  + `WebClientConfig` met singleton `inventoryWebClient` (zie "WebClient-fundering"
  hieronder). Test-`application.yml`-exclusies zijn verwijderd (valkuil #8).
  Testcontainers MySQL via gedeelde `MySqlTestSupport` (mysql:8.4, lazy static init).
- **Gateway-route recipe dekt `/api/recipes/**`** â€” nog gÃ©Ã©n `/admin/**`-predicate
  naar recipe-service (valkuil #22/#37; fixen in slice 4g: een `recipe-admin` route
  VÃ“Ã“R de bestaande `inventory-admin` `/admin/**`-route, want de gateway neemt de
  eerste match).
- Security-patroon is nu gekopieerd uit inventory (slice 3c): `SecurityConfig`
  (RS256-decode met public key uit env, fail-fast; **/error moet permitAll zijn** â€”
  zie les 8 hieronder), `InternalSecretFilter` (order -102), `HouseholdContextFilter`
  (X-Household-Id â†” hh-claim), `ApiExceptionAdvice` (RFC-7807).
- Domein-patroon (inventory `Product`): immutabele final klassen + factory-methods
  (`createX/restore/fork`), handgeschreven accessors (geen `@Data`),
  `IllegalStateException` voor ongeldige statusovergangen, `IllegalArgumentException`
  voor ongeldige input.

## Slice-plan (rood/groen per slice, Ã©Ã©n commit per slice)

| Slice | Leverbaar | Status | Commit |
|---|---|---|---|
| 4a | Domein: Recipe (scope, submit/approve/reject/fork/update), RecipeIngredient, Rating/RatingSummary; repository-ports; pure domein-tests | âœ… groen (32 tests: 24+7+1 smoke) | `c86a81c` |
| 4b | Flyway-migraties (recipes/recipe_ingredients/recipe_tags/ratings) + JPA-entities + repository-adapters (effectieve-catalogus-query, tenant-filter), Testcontainers MySQL, ArchUnit | âœ… groen (52 tests: +20 persistentie/smoke) | `fa5bd7c` |
| 4c | Security: RS256-JWT, ROLE_ADMIN, X-Household-Id â†” hh-claim, RFC-7807, InternalSecretFilter + WebClient-fundering (singleton inventoryWebClient) | âœ… groen (72 tests: +16 security/wiring/parse) | `3d68640` |
| 4d | Recepten-API: GET list/detail (incl. rating-gemiddelde), POST handmatig, submit-for-review, fork | âœ… groen (83 tests: +11 API + security-404â†’200) | *deze commit* |
| 4e | Ratings: POST /api/recipes/{id}/ratings (score 1-5 + comment) — upsert per huishouden (default V1) | ✅ groen (88 tests: +5 API) | *deze commit* |
| 4f | Available + generate: GET /api/recipes/available (coverage-scoring via inventory-client; default V3) + POST /api/recipes/generate (LlmClient-port + stub; zonder LLM -> bestaand beste recept, §5.3; default V4) + V2 allergeen-filter | ✅ groen (99 tests: +6 unit +5 API; inventory +3) | *deze commit* |
| 4g | Admin: /admin/submissions/recipes (list/approve/reject) + /admin/recipes (POST/PUT) + gateway-route vÃ³Ã³r inventory-admin | â€” | â€” |
| 4h | Interne API's: GET /internal/recipes?ids=â€¦ + /internal/recipes/search?ingredients=â€¦ + secret-guard | â€” | â€” |
| 4i | Catalogus-cache laag 2: Caffeine TTL 300s + invalidatie op mutaties (patroon 3i) | â€” | â€” |
| 4j | Seeds: 20-30 GLOBAL recepten (TheMealDB-afgeleid + ingredient-mapping.json â†’ EAN's) + runner + attribution | â€” | â€” |
| 4k | Fase-afsluiting: mvn verify, compose + e2e, docs/ai-use.md, AGENTS Â§8 | â€” | â€” |

## Domeinontwerp slice 4a (beslissingen)

- `Scope`: GLOBAL | PENDING | HOUSEHOLD (idem inventory Â§3.3). Effectieve catalogus =
  GLOBAL + eigen HOUSEHOLD + eigen PENDING (spec Â§3.4).
- `Recipe` immutable; overgangen: HOUSEHOLD â†’(submit) PENDING â†’(approve) GLOBAL
  (ownerHouseholdId=null, submittedBy/at blijft voor audit) â†’(reject+reason) HOUSEHOLD.
  Ongeldige overgang = `IllegalStateException` (auth/inventory-patroon).
- **Admin-update (`update(...)`)**: fase 3 had dit als ontwerpschuld opgeschoven
  ("immutable domein zonder update-semantiek"); fase 4 levert PUT /admin/recipes/{id}
  (spec Â§4.2), dus `update(...)` bestaat nu â€” **beperkt tot GLOBAL** (ISE daarbuiten).
  Het eigen-huishouden-edit-pad (PUT /api/recipes/{id}) staat nÃ­Ã©t in de spec: bewust
  niet gebouwd (YAGNI; toevoegen wanneer een use-case het vraagt).
- `fork(...)`: alleen van GLOBAL; nieuwe HOUSEHOLD-entry met `forkedFromRecipeId`;
  `aiGenerated`-herkomst blijft bewaard (provenance). Recepten hebben geen EAN-uniek
  probleem â†’ geen fork-without-EAN-beslissing nodig (verschilt van products 3d).
- `RecipeIngredient` is een record (productEan13, quantity, unit): ean13 verplicht +
  13 cijfers (verwijst naar de productcatalogus â€” recepten verwijzen naar bestaande
  producten, nooit losse tekst), quantity > 0, unit verplicht.
- **Tags**: `Set<String>`, genormaliseerd in de domeinlaag (trim + uppercase, blanco's
  weg, dupes eruit) â€” deterministische filters (Â§4.4) en fase-5-scoring. Bewust gÃ©Ã©n
  enum: de TheMealDB-seeds (4j) hebben categorieÃ«n die niet in een vaste lijst passen;
  filters/scoring vergelijken genormaliseerde strings.
- **Rating**: record (id, recipeId, householdId, score 1-5, optionele comment).
  Unique-per-huishouden-semantiek (upsert vs. meerdere) is nÃ­Ã©t in de spec beslist â€”
  beslissen in 4e; de repository-port is daarvoor bewust minimal
  (`save` + `findSummaryByRecipeId`).
- **RatingSummary** (read-model): gebruikersbeslissing fase 4 â€” het recept-detail toont
  gemiddelde score + aantal ratings; `Optional.empty()` als er geen ratings zijn.
- Allergeen-filter (Â§4.4): hoort nÃ­Ã©t in de repository (die kent geen product-allergenen)
  maar in de applicatielaag via een inventory-client â€” ontworpt in 4f.

## Gebruikersbeslissingen fase 4 (2026-12-06)

1. **Voorraad-integratie = echte HTTP-client** (niet port+stub): recipe-service roept
   `GET /internal/items?householdId=â€¦` van inventory-service aan (bestaat sinds 3h)
   voor `/api/recipes/available`-scoring; compose krijgt `INTERNAL_SHARED_SECRET` +
   depends_on inventory. Laag-1 cache komt formeel in fase 5.
2. **Recept-detail toont rating-gemiddelde** (averageScore + ratingCount) â€” POST
   /ratings blijft de enige write.
3. Slice-orde 4a-4k zoals hierboven bevestigd.

## WebClient-fundering (gebruikersbeslissing, slice 4c)

**Patroon (verplicht voor Ã©lke service die met een andere service praat)**: Ã©Ã©n
singleton `WebClient`-bean per downstream-service, gebouwd in een `WebClientConfig`
in `adapter.out.clients`, met base-url uit config (env-var, compose-netwerk-default).
De clients die de WebClient nodig hebben krijgen die via **constructor-injectie**
(geen field-injectie, geen `new WebClient` in de code). De
`X-Internal-Secret`-header hoort **niet** in de config maar per-request in de
adapter-die de interne route aanroept (Ã©Ã©n WebClient kan zowel interne als
niet-interne calls doen; de secret is een concern van de interne calls).

Recept (al gebouwd in 4c):

```java
// adapter/out/clients/WebClientConfig.java
@Bean
public WebClient inventoryWebClient(
    @Value("${recipe.clients.inventory.base-url:http://inventory-service:8081}")
        String inventoryBaseUrl) {
  return WebClient.builder().baseUrl(inventoryBaseUrl).build();
}
```

Config (`application.yml`): `recipe.clients.inventory.base-url` (env
`INVENTORY_SERVICE_BASEURL`) + `recipe.clients.inventory.internal-secret` (env
`INTERNAL_SHARED_SECRET`). Dependency: **alleen `spring-webflux`-library** (geen
`starter-webflux` â€” de app blijft servlet-MVC). Wiring bewaakt door
`WebClientConfigTest` (singleton + de request-URL is de geconfigureerde base-url).

**Fase 5** (menu, shopping-list, notification) volgt hetzelfde patroon: eigen
`WebClientConfig` per service met beans voor Ã©lke downstream (menuâ†’auth/recipe/
inventory; shopping-listâ†’recipe/inventory). Zie "Fase 5" hieronder.

## Valkuilen / lessen (live)

1. **`Recipe.restore(...)` is het enige pad naar een GLOBAL entry met
   `aiGenerated=true`** â€” `createAiGenerated` is per definitie HOUSEHOLD. Tests die
   deze combinatie nodig hebben (fork-herkomst) moeten restore gebruiken.
2. **Flyway MySQL-artefact = `flyway-mysql`** (â†’ AGENTS Â§8.41): niet
   `flyway-database-mysql` (die naam bestaat niet; postgres heet wÃ©l
   `flyway-database-postgresql`). Onbekend artefact â†’ POM-buildfout "version
   missing" (fail-fast, maar de naam is verleidelijk).
3. **Hibernate 7 aggregate-tuples zijn fragiel** (â†’ AGENTS Â§8.42):
   `select avg(score), count(...)` gaf op een lege resultset `Object[1]` i.p.v.
   `Object[2]` â†’ ArrayIndexOutOfBounds in de adapter. Fix: ruwe kolom selecteren
   (`List<Integer> scoresByRecipeId`) en in Java aggregeren.
4. **Ontbrekende import in een Spring Data-interface gaf geen compile-fout maar
   `NoClassDefFoundError: List`** bij runtime-repository-reflection (â†’ AGENTS Â§8.43,
   verwant aan Â§8.16 stale-compile). Eerste refuge: `clean test`.
5. **Ratings hebben een FK naar recipes** (spec-migratie) â€” integratietests moeten
   eerst een echt recept aanmaken voordat ze een rating opslaan (de DB dwingt
   referentiÃ«le integriteit af; dat is gewenst gedrag, geen bug).
6. **BigDecimal-schaal in roundtrip-tests**: DECIMAL(10,3) geeft scale 3 terug;
   `BigDecimal.equals` kijkt naar schaal â†’ vergelijk met `isEqualByComparingTo`.
7. **MySQL Testcontainers-URL**: `allowPublicKeyRetrieval=true&useSSL=false&
   serverTimezone=UTC` toevoegen (mysql-connector-j 9+ tegen caching_sha2_password
   over unencrypted TCP) â€” zie `MySqlTestSupport`. EÃ©n gedeelde container voor alle
   testklassen (lazy static init) i.p.v. Ã©Ã©n per klasse.
8. **`/error`-forward moet permitAll zijn in de security-chain** (gemeten, slice 4c):
   een request naar een unmapped pad (nog geen controller â†’ 404) forwardt naar
   `/error`; `AuthorizationFilter` heeft `filterErrorDispatch=true`, dus anonieme
   404's kregen **401** i.p.v. 404 (security-tests met "404 = door de security-laag"
   faalden dan schitterend verward). Fix: `.requestMatchers("/error").permitAll()` vÃ³Ã³r
   de `/internal/**`-regel. Dit gold allÃ©Ã©n omdat de security-tests een pad without
   controller raakten; in de app zelf is `/error` al bereikbaar via de container.
   â†’ Mogelijk ook in **inventory/auth** aanwezig (daar zijn de tests op 404-ankers
   gebouwd â€” check of die 404's Ã¼berhaupt "echt" zijn of toevallig doorkwamen;
   AGENTS Â§8.38 is hier de verwante les).
9. **WebClient fout-messaging isnull**: `WebClientRequestException` heeft een
   `null`-message; het URL-bewijs zit in de reactor-checkpoint-log. Test de base-url
   dus niet via `hasMessageContaining` maar via een `ExchangeFilterFunction` die de
   gebouwde `ClientRequest.url()` vangt (zie `WebClientConfigTest`).
10. **Edit-tool-pom.xml-corruptie**: twee edits met een kapotte parameterstructuur
    hebben `recipe-service/pom.xml` Ã©Ã©n keer beschadigd (gerepliceerde regels).
    Lessie: na een pom-edit altijd `read` op het gewijzigde bereik vÃ³Ã³r de build;
    XML heeft geen compiler die dit voor je checkt (de Maven-POM-parse wel, maar
    dan is de build al gestart).

## Fase 5 â€” wat er nog komt (spec Â§9: menu + shopping-list + notification)

Fase 5 is de laatste grote fase vÃ³Ã³r polish (fase 6). Opdrachtgever (gebruiker)
wil dat **Ã©lke service die met een andere service praat het WebClient-singleton-
patroon** hierboven toepast. Concreet:

- **JWT-trust-retrofit (slice 0, gebruikersbeslissing dec 2026)**: hybride
  gateway-model â€” gateway valideert RS256 Ã©Ã©n keer + injecteert headers
  (`X-User-Id`/`X-Household-Id`/`X-Role`) + `X-Gateway-Secret`; services trusten
  headers + secret-guard i.p.v. zelf te decoderen. Volledig uitgewerkt in
  `docs/handoff-next.md` ("JWT-architectuurbeslissing"), beslist in spec Â§10.

- **menu-service** (poort 8083): `WebClientConfig` met beans voor auth
  (`/internal/households/{id}/diet-profiles`), recipe (`/internal/recipes`,
  `/internal/recipes/search`) en inventory (`/internal/items`). Rule-based engine +
  LlmClient-port (OpenAI-compatibel) + fallback (spec Â§5.1/Â§5.2). SSE niet hier.
- **shopping-list-service** (poort 8085): `WebClientConfig` met recipe + inventory
  clients; SSE-stream voor list-updates; generate-from-menu.
- **notification-service** (poort 8086): stateless; SMTP â†’ Mailpit in dev; QR voor
  invites; expiring/submission/invite-mails. Geen WebClient nodig (ontvangt alleen).
- **Gateway (fase 5-deel)**: JWT-filter + rate limiting op de gateway zelf (nu nog
  scaffold uit fase 1), `/admin/**`-ADMIN-claim-check, client-caches (laag 1).
- **Fase-4-rest** (4dâ€“4k) moet vÃ³Ã³r/aan fase 5 af zijn: 4d recepten-API, 4e ratings,
  4f available+generate (gebruikt de `inventoryWebClient`-singleton), 4g admin +
  gateway-predicate, 4h interne API's, 4i cache laag 2, 4j seeds, 4k afsluiting.

## Volgende stap

**Slice 4g — admin** (spec §4.2 + default V5 `docs/open-questions-fase4-5.md`:
**geen gateway-aggregaat** — recipe exponent `/admin/submissions/recipes` +
`/admin/recipes`; gateway-route `recipe-admin` VÓÓR `inventory-admin`):
- `application`: `AdminRecipeUseCases` (listPending, approve, reject + reason,
  createGlobal, update GLOBAL-only — domein-`update(...)` bestaat al sinds 4a).
- `adapter.in`: `RecipeAdminController` (`/admin/submissions/recipes`,
  `/admin/submissions/recipes/{id}/approve|reject`, `/admin/recipes` POST/PUT).
  Security: `/admin/**` → ROLE_ADMIN (bestaat al sinds 4c).
- `api-gateway`: nieuwe route `recipe-admin` (`/admin/submissions/recipes/**`,
  `/admin/recipes/**`) VÓÓR de `inventory-admin`-route (eerste match wint, §8.22/#37;
  predicate ↔ controller letterlijk vergelijken).
- SecurityFilterChainTest: `adminOnAdminPathPassesToTheController` 404 → 200 zodra
  de controller bestaat (§8.38).
- Tests: `RecipeAdminApiTest` (Testcontainers MySQL): list/approve/reject +
  createGlobal + update + tenant-grens (user → 403 op /admin/**).

**Slice 4f afgerond** — notities:
- Defaults uitgevoerd: V3 (coverage-ranking; `missingOnly` = nul missend), V4 (generate
  zonder LLM → 200 + metadata `performed=false, reason=no-llm`, géén 409), V2
  (allergenen: inventory `Product.allergens` + `/internal/products/allergens` +
  `avoidAllergen`-filter in recipe; seeds regenereren met afgeleide allergenen).
- **Valkuilen** (→ AGENTS §8):
  1. `@ConditionalOnMissingBean` op een `@Profile`-config wist de test-stub niet
     (NoUniqueBeanDefinitionException "found 2") — fixes: `@Primary` op de test-stub.
  2. Stale-compile sloeg weer toe (§8.16): "Unresolved compilation problem" in een
     500-spoor → `clean test` als eerste refuge.
  3. Tweede InventoryClient-bean in tests = dubbele definitie → test-stubs moeten
     `@Primary` krijgen of de app-stub uitschakelen.
- Inventory: 127 tests groen (allergenen-veld + interne route + tenant-negative case).
- Compose: recipe krijgt `SPRING_PROFILES_ACTIVE=stub-clients` (app-zonder-LLM) +
  depends_on inventory.
