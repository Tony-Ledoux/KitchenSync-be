# Handoff — Fase 4 (recipe-service)

> Live bijgewerkt per afgeronde slice. Doel: een volgende sessie (of mens) kan
> hier zonder contextverlies verder werken. **Laatst bijgewerkt: slice 4b (Flyway +
> JPA-persistentie + Testcontainers MySQL) afgerond — volgende: 4c (security-laag).**

## State

- **Fase 2 (auth-service) en fase 3 (inventory-service) zijn afgerond** (zie
  `docs/handoff-fase3.md` voor de inventory-state en -patronen).
- **Fase 4 = recipe-service** (spec §3.4 datamodellen, §4.4 recipe-API, §4.2 admin,
  §4.7 interne API's, §5.3 AI-zonder-LLM, §5.4 laag 2 caching). MySQL `recipe_db`,
  poort 8082. Scaffold bestaat al: pom (JPA, mysql-connector, Testcontainers mysql +
  junit-jupiter), smoke-test, compose-entry, Dockerfile.
- Test-`application.yml`-exclusies zijn verwijderd (valkuil #8: weghalen zodra
  Testcontainers/JPA binnengaat — gebeurd in slice 4b). Testcontainers MySQL via
  gedeelde `MySqlTestSupport` (mysql:8.4, lazy static init, één container voor alle
  testklassen).
- Gateway-route recipe dekt `/api/recipes/**` — **nog géén `/admin/**`-predicate naar
  recipe-service** (valkuil #22/#37; fixen in slice 4g: een `recipe-admin` route VÓÓR
  de bestaande `inventory-admin` `/admin/**`-route, want de gateway neemt de eerste
  match).
- Security-patroon om te kopiëren uit inventory: `SecurityConfig` (RS256-decode met
  public key uit env, fail-fast), `InternalSecretFilter` (order -102, secret uit env,
  fail-closed 404), `HouseholdContextFilter` (X-Household-Id ↔ hh-claim), RFC-7807-advice.
- Domein-patroon om te volgen (inventory `Product`): immutabele final klassen +
  factory-methods (`createX/restore/fork`), handgeschreven accessors (geen `@Data`),
  `IllegalStateException` voor ongeldige statusovergangen, `IllegalArgumentException`
  voor ongeldige input.

## Slice-plan (rood/groen per slice, één commit per slice)

| Slice | Leverbaar | Status | Commit |
|---|---|---|---|
| 4a | Domein: Recipe (scope, submit/approve/reject/fork/update), RecipeIngredient, Rating/RatingSummary; repository-ports; pure domein-tests | ✅ groen (32 tests: 24+7+1 smoke) | `c86a81c` |
| 4b | Flyway-migraties (recipes/recipe_ingredients/recipe_tags/ratings) + JPA-entities + repository-adapters (effectieve-catalogus-query, tenant-filter), Testcontainers MySQL, ArchUnit | ✅ groen (52 tests: +20 persistentie/smoke) | zie commit hieronder |
| 4c | Security: RS256-JWT, ROLE_ADMIN, X-Household-Id ↔ hh-claim, RFC-7807, InternalSecretFilter | — | — |
| 4d | Recepten-API: GET list/detail (incl. rating-gemiddelde), POST handmatig, submit-for-review, fork | — | — |
| 4e | Ratings: POST /api/recipes/{id}/ratings (score 1-5 + comment) | — | — |
| 4f | Available + generate: GET /api/recipes/available (rule-based, voorraad-scoring via inventory-client) + POST /api/recipes/generate (LlmClient-port + stub; zonder LLM → bestaand beste recept, §5.3) | — | — |
| 4g | Admin: /admin/submissions/recipes (list/approve/reject) + /admin/recipes (POST/PUT) + gateway-route vóór inventory-admin | — | — |
| 4h | Interne API's: GET /internal/recipes?ids=… + /internal/recipes/search?ingredients=… + secret-guard | — | — |
| 4i | Catalogus-cache laag 2: Caffeine TTL 300s + invalidatie op mutaties (patroon 3i) | — | — |
| 4j | Seeds: 20-30 GLOBAL recepten (TheMealDB-afgeleid + ingredient-mapping.json → EAN's) + runner + attribution | — | — |
| 4k | Fase-afsluiting: mvn verify, compose + e2e, docs/ai-use.md, AGENTS §8 | — | — |

## Domeinontwerp slice 4a (beslissingen)

- `Scope`: GLOBAL | PENDING | HOUSEHOLD (idem inventory §3.3). Effectieve catalogus =
  GLOBAL + eigen HOUSEHOLD + eigen PENDING (spec §3.4).
- `Recipe` immutable; overgangen: HOUSEHOLD →(submit) PENDING →(approve) GLOBAL
  (ownerHouseholdId=null, submittedBy/at blijft voor audit) →(reject+reason) HOUSEHOLD.
  Ongeldige overgang = `IllegalStateException` (auth/inventory-patroon).
- **Admin-update (`update(...)`)**: fase 3 had dit als ontwerpschuld opgeschoven
  ("immutable domein zonder update-semantiek"); fase 4 levert PUT /admin/recipes/{id}
  (spec §4.2), dus `update(...)` bestaat nu — **beperkt tot GLOBAL** (ISE daarbuiten).
  Het eigen-huishouden-edit-pad (PUT /api/recipes/{id}) staat níét in de spec: bewust
  niet gebouwd (YAGNI; toevoegen wanneer een use-case het vraagt).
- `fork(...)`: alleen van GLOBAL; nieuwe HOUSEHOLD-entry met `forkedFromRecipeId`;
  `aiGenerated`-herkomst blijft bewaard (provenance). Recepten hebben geen EAN-uniek
  probleem → geen fork-without-EAN-beslissing nodig (verschilt van products 3d).
- `RecipeIngredient` is een record (productEan13, quantity, unit): ean13 verplicht +
  13 cijfers (verwijst naar de productcatalogus — recepten verwijzen naar bestaande
  producten, nooit losse tekst), quantity > 0, unit verplicht.
- **Tags**: `Set<String>`, genormaliseerd in de domeinlaag (trim + uppercase, blanco's
  weg, dupes eruit) — deterministische filters (§4.4) en fase-5-scoring. Bewust géén
  enum: de TheMealDB-seeds (4j) hebben categorieën die niet in een vaste lijst passen;
  filters/scoring vergelijken genormaliseerde strings.
- **Rating**: record (id, recipeId, householdId, score 1-5, optionele comment).
  Unique-per-huishouden-semantiek (upsert vs. meerdere) is níét in de spec beslist —
  beslissen in 4e; de repository-port is daarvoor bewust minimal
  (`save` + `findSummaryByRecipeId`).
- **RatingSummary** (read-model): gebruikersbeslissing fase 4 — het recept-detail toont
  gemiddelde score + aantal ratings; `Optional.empty()` als er geen ratings zijn.
- Allergeen-filter (§4.4): hoort níét in de repository (die kent geen product-allergenen)
  maar in de applicatielaag via een inventory-client — ontworpt in 4f.

## Gebruikersbeslissingen fase 4 (2026-12-06)

1. **Voorraad-integratie = echte HTTP-client** (niet port+stub): recipe-service roept
   `GET /internal/items?householdId=…` van inventory-service aan (bestaat sinds 3h)
   voor `/api/recipes/available`-scoring; compose krijgt `INTERNAL_SHARED_SECRET` +
   depends_on inventory. Laag-1 cache komt formeel in fase 5.
2. **Recept-detail toont rating-gemiddelde** (averageScore + ratingCount) — POST
   /ratings blijft de enige write.
3. Slice-orde 4a-4k zoals hierboven bevestigd.

## Valkuilen / lessen (live)

1. **`Recipe.restore(...)` is het enige pad naar een GLOBAL entry met
   `aiGenerated=true`** — `createAiGenerated` is per definitie HOUSEHOLD. Tests die
   deze combinatie nodig hebben (fork-herkomst) moeten restore gebruiken.
2. **Flyway MySQL-artefact = `flyway-mysql`** (→ AGENTS §8.41): niet
   `flyway-database-mysql` (die naam bestaat niet; postgres heet wél
   `flyway-database-postgresql`). Onbekend artefact → POM-buildfout "version
   missing" (fail-fast, maar de naam is verleidelijk).
3. **Hibernate 7 aggregate-tuples zijn fragiel** (→ AGENTS §8.42):
   `select avg(score), count(...)` gaf op een lege resultset `Object[1]` i.p.v.
   `Object[2]` → ArrayIndexOutOfBounds in de adapter. Fix: ruwe kolom selecteren
   (`List<Integer> scoresByRecipeId`) en in Java aggregeren.
4. **Ontbrekende import in een Spring Data-interface gaf geen compile-fout maar
   `NoClassDefFoundError: List`** bij runtime-repository-reflection (→ AGENTS §8.43,
   verwant aan §8.16 stale-compile). Eerste refuge: `clean test`.
5. **Ratings hebben een FK naar recipes** (spec-migratie) — integratietests moeten
   eerst een echt recept aanmaken voordat ze een rating opslaan (de DB dwingt
   referentiële integriteit af; dat is gewenst gedrag, geen bug).
6. **BigDecimal-schaal in roundtrip-tests**: DECIMAL(10,3) geeft scale 3 terug;
   `BigDecimal.equals` kijkt naar schaal → vergelijk met `isEqualByComparingTo`.
7. **MySQL Testcontainers-URL**: `allowPublicKeyRetrieval=true&useSSL=false&
   serverTimezone=UTC` toevoegen (mysql-connector-j 9+ tegen caching_sha2_password
   over unencrypted TCP) — zie `MySqlTestSupport`. Eén gedeelde container voor alle
   testklassen (lazy static init) i.p.v. één per klasse.

## Volgende stap

**Slice 4c — security-laag** (patroon inventory 3c):
- `SecurityConfig`: RS256-decode met public key uit `recipe.jwt.public-key-pem`
  (env `JWT_PUBLIC_KEY_PEM`, fail-fast), ROLE_ADMIN op `/admin/**`, `/internal/**`
  permitAll + secret-guard, `/api/**` authenticated.
- `InternalSecretFilter` (order -102, secret uit `INTERNAL_SHARED_SECRET`,
  fail-closed 404) + `HouseholdContextFilter` (X-Household-Id ↔ hh-claim).
- RFC-7807 `ApiExceptionAdvice` (ISE → 409/422? inventory-patroon: ISE → conflict,
  IAE → 400; exacte mapping overnemen uit inventory `ApiExceptionAdvice`).
- compose: `JWT_PUBLIC_KEY_PEM` env_file (dev-jwt.env) + `INTERNAL_SHARED_SECRET`
  + depends_on auth-service? (inventory-patroon: alleen env, geen depends_on nodig
  behalve DB). Test: SecurityFilterChainTest-patroon uit inventory.
