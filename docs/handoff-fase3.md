# Handoff — Fase 3 (inventory-service)

> Live bijgewerkt per afgeronde slice. Doel: een volgende sessie (of mens) kan
> hier zonder contextverlies verder werken. **Laatst bijgewerkt: fase 3 afgerond
> (slices 3a–3k); volgende fase = recipe-service (fase 4) of notification-service
> (fase 5) — zie "Volgende stap" onderaan.**

## State

- **Fase 2 (auth-service) is afgerond**: 76 tests groen, token-tweeluik, hh-cache (laag 3).
- **Fase 3 = inventory-service** (spec §3.3 datamodellen, §4.2 admin, §4.3 inventory-API,
  §4.7 interne API's, §5.4 laag 2 caching). MongoDB `inventory_db`, poort 8081.
- Scaffold bestaat al: pom (mongo-starter, Testcontainers mongodb + junit-jupiter),
  smoke-test, compose-entry, Dockerfile. Test-`application.yml` exclusen nu de Mongo-
  autoconfiguraties (valkuil #8: weghalen zodra Testcontainers binnengaat, slice 3b).
- Gateway-route inventory dekt `/api/items/**,/api/catalog/**,/api/waste/**` —
  **nog géén `/admin/**`-predicate naar inventory** (valkuil #22, fixen in slice 3g).
- Auth-patroon om te volgen: immutabele final domeinklassen + factory-methods
  (`createX/restore`), handgeschreven accessors (geen `@Data`), AssertJ pure tests,
  `IllegalStateException` voor ongeldige statusovergangen.
- Tokens: RS256, claims `sub/email/role/hh/hhRole` (zie `JwtTokenIssuer`). Inventory
  decodeert met public key uit config; sleutels delen via env (slice 3c).

## Slice-plan (rood/groen per slice, één commit per slice)

| Slice | Leverbaar | Status | Commit |
|---|---|---|---|
| 3a | Domein: Product (scope, StorageRule, forbiddenLocations), Item (expiry + herberekening), DiscardedItem; pure domein-tests | ✅ groen (29 tests) | `b5c545d` |
| 3b | Persistentie: Mongo Testcontainers, repositories (effectieve-catalogus-query, tenant-filter), ArchUnit | ✅ groen (44 tests) | `c82476d` |
| 3c | Security: RS256-JWT, ROLE_ADMIN, X-Household-Id ↔ hh-claim, RFC-7807 | ✅ groen (inv 59 + auth 78 tests; compose+draaiend bewezen) | `80f2417` |
| 3d | Catalogus-API: GET list/detail, POST HOUSEHOLD, submit-for-review, fork | ✅ groen (inv 81 tests) | `c8b8b5c` |
| 3e | Items-API: GET/POST/PATCH/discard, 422 forbidden location | ✅ groen (inv 98 tests) | `564c666` |
| 3f | Afvalhistoriek + GET /api/waste/summary (stats: totaal/per maand/per categorie) | ✅ groen (inv 102 tests) | `8923c49` |
| 3g | Admin: /admin/submissions (lijst/approve/reject), /admin/products + gateway-predicate | ✅ groen (inv 110 + gw 7 tests) | `8d60371` |
| 3h | Expiring-scheduler → notification-port (stub) + GET /internal/items + secret-guard | ✅ groen (inv 117 tests) | `b084215` |
| 3i | Catalogus-cache laag 2: Caffeine TTL 300s, invalidatie op mutaties, spy-tests (§5.5) | ✅ groen (inv 124 tests) | `8b1836f` |
| 3j | Seeds 90 GLOBAL EAN-producten (eigen set + checkdigits) + runner + attribution | ✅ groen (inv 126 tests) | `264dae5` |
| 3k | Fase-afsluiting: volledige verify, compose+seeds+e2e, docs | ✅ afgerond | zie commit hieronder |
| 3d | Catalogus-API: GET list/detail, POST HOUSEHOLD, submit-for-review, fork | — | — |
| 3e | Items-API: GET/POST/PATCH/discard, 422 forbidden location | — | — |
| 3f | Afvalhistoriek + GET /api/waste/summary (stats: totaal/per maand/per categorie) | — | — |
| 3g | Admin: /admin/submissions (lijst/approve/reject), /admin/products + gateway-predicate | — | — |
| 3h | Expiring-scheduler → notification-port (stub, mail komt fase 5) + GET /internal/items | — | — |
| 3i | Catalogus-cache laag 2: Caffeine TTL 300s, @CacheEvict op mutaties, spy-tests (§5.5) | — | — |
| 3j | Seed ±80 GLOBAL EAN-producten (afgeleide JSON + runner) + docs/seed-attribution.md | — | — |
| 3k | Fase-afsluiting: mvn verify, compose, ai-use.md, AGENTS §8, diff-commit | — | — |

## Domeinontwerp slice 3a (beslissingen)

- `Scope`: GLOBAL | PENDING | HOUSEHOLD. Effectieve catalogus = GLOBAL + eigen
  HOUSEHOLD + eigen PENDING (spec §3.3).
- `StorageRule`: record (location, shelfLifeDays). `maxDays?` uit §3.3 bewust weggelaten
  (YAGNI — toevoegen wanneer een use-case het vraagt).
- `forbiddenLocations` → domein-exceptie `ForbiddenLocationException` (adapter mapt naar
  422, spec §3.3). Invariant: `defaultLocation` mag niet in `forbiddenLocations` staan.
- `expiryDate` is `LocalDate` (dag-granulariteit): `addedAt + shelfLifeDays(location)`;
  herberekening bij location-wijziging; handmatig item (zonder product) → expiry null.
- Overgangen: HOUSEHOLD →(submit) PENDING →(approve) GLOBAL (ownerHouseholdId=null,
  submittedBy blijft voor audit) →(reject+reason) HOUSEHOLD. Ongeldige overgang =
  IllegalStateException (auth-patroon).
- `Item.discard()` → status DISCARDED; de use-case schrijft een `DiscardedItem`
  (UBL-term) met reason EXPIRED|SPOILED|OTHER.
- `quantity` = BigDecimal (bv. 2.5 kg), `unit` = String.
- Fork: nieuwe HOUSEHOLD-entry met `forkedFromProductId`, eigen id, nieuwe owner.
- EAN-13: validatie op 13 cijfers (check-digit niet afgedwongen — seeds gebruiken echte
  EAN's maar de domeinlaag blijft per spec simpelijk).

## Valkuilen / lessen (live)

1. **`OptionalInt` + AssertJ**: `assertThat(optionalInt).isEqualTo(3)` faalt
   (vergelijkt OptionalInt met Integer). Gebruik `isEqualTo(OptionalInt.of(3))`.
2. **Factory-helper met `UUID.randomUUID()` per aanroep**: in tests die dezelfde
   "global" product 2× aanroepen (`global().id()` vs. de fork) krijg je twee
   verschillende UUID's → schijn-faal. Houd de helper-output in een lokale variabele.
3. **Maven-exit via PowerShell**: `mvnw.cmd ... 2>&1` Treat de JVM-stderr-warnings
   als NativeCommandError; `2>$null` + `$LASTEXITCODE` geeft de echte exit-code.
4. **Tijdszones in domein-tests**: `Item.create(..., addedOn)` gebruikt de
   doorgegeven datum (niet `now()`) voor expiry — anders worden tests non-deterministisch.
5. **Boot 4 / Spring Data MongoDB 5.x: UUID-representation-expliciet** (nieuwe valkuil):
   de property `spring.data.mongodb.uuid-representation` is **verdwenen** en de default is
   nu `UNSPECIFIED` → "The uuidRepresentation has not been specified, so the UUID cannot be
   encoded" bij elke write. Fix: `MongoClientSettingsBuilderCustomizer`-bean met
   `UuidRepresentation.STANDARD` (MongoConfig.java). Bron: officiële Spring Data-migration
   guide 4.x→5.x + `javap` op de jar (spring-configuration-metadata.json).
6. **MongoTest-isolatie**: `@Transactional` rollback werkt níét bij MongoDB (geen
   transacties zonder replica-set-tx-support in deze setup). Fix: `dropCollection` per test
   in `@BeforeEach` (RepositoryAdapterTest). De container wordt over de suite gedeeld.
7. **BasicDocument limited**: `Query.addCriteria` met twee null-criteria (bijv. een $or-top
   plus een losse filter) gooit "you can't add a second 'null' criteria". Fix: alle criteria
   in één `andOperator(...)`-samenstelling gooien (ProductRepositoryAdapter.effectiveCriteria).
8. **MongoTemplate.findOne geeft T terug (nullable), geen Optional** — anders dan de
   MongoRepository-`findById`. Gebruik `Optional.ofNullable(...)` in de adapter.
9. **Spring Security 7: `AbstractJwtAuthenticationToken` bestaat niet meer** (AGENTS §8.27):
   voor JWT-authenticatie `instanceof JwtAuthenticationToken` (`getToken()` geërfd).
10. **Spring 7 ProblemDetail** (AGENTS §8.26): geen `getProperty(String)` — alleen
    `getProperties()`; `UNPROCESSABLE_ENTITY` deprecated → `UNPROCESSABLE_CONTENT`;
    `forStatusAndDetail` laat `type` null (serializer voert about:blank in).
11. **JwtTokenIssuer constructor-laad bug** (AGENTS §8.28): `@ConfigurationProperties`
    setter-binding bound ná de constructor — de issuer negeerde `JWT_PRIVATE_KEY_PEM`
    stilzwijgend. Fix: `@PostConstruct initKeys()` + `JwtTokenIssuerKeyConfigTest`.
12. **Boot 4.1.3 Mongo-URI-binding kapot** (AGENTS §8.29 + docs/beperking-8.29.md): élke
    externe property-bron voor `spring.data.mongodb.*` wordt genegeerd (gemeten: -D,
    --args, env, JSON, externe config) — alleen de yml-default wint; tests binden wél.
    Workaround: `MongoClientUriCustomizer` leest `MONGO_URI` (env) rechtstreeks, met
    property-fallback voor Testcontainers. **Tweede valkuil erin**: de customizer moet
    `@Order(LOWEST_PRECEDENCE)` hebben — Boot's eigen `StandardMongoClientSettingsBuilderCustomizer`
    (order 0) past de kapotte localhost-URI ná een customizer met gelage/hogere order, en
    overschrijft die dan. Eerdere `@Order(0)`-poging faalde daarom (gemeten, niet aangenomen).
13. **Mongo `Query.addCriteria` na `new Query(orCriteria)` laat criteria stilzwijgend vallen**
    (AGENTS §8.33): `findEffectiveByEan13` gaf het eerste effectieve product terug voor
    ÉLKE EAN — de toegevoegde ean13-criteria werd genegeerd. Fix: alle criteria in één
    `new Criteria().andOperator(effective, eanCriteria)` + `Query.query(...)`. Bewaakt door
    `EanFilterReproTest`. Lessie: filters die via addCriteriacomposition komen moeten op
    een ANDERE EAN geverifieerd worden (negative case), niet alleen presence/absence.
14. **`@AuthenticationPrincipal` levert de principal (het `Jwt`-object), niet de
    `JwtAuthenticationToken`** (AGENTS §8.34): een controller-parameter van type
    `JwtAuthenticationToken` is stil `null` → NPE in de helper. Gebruik `Jwt jwt` en
    `jwt.getClaimAsString("hh")` / `jwt.getSubject()`.
15. **Token-subs in API-tests moeten UUID's zijn**: de controller mapt `sub → UUID`;
    `"u-a"` geeft een still 400 bad-request via de IAE-advice.

## Gebruikersbeslissingen slice 3d (2026-12-06)

- **Minimale DTO** (YAGNI) voor POST /api/catalog/products: name + defaultLocation
  verplicht; ean13 optioneel (domein: `validateEan13Optional`), category/description/
  storageRules/forbiddenLocations optioneel.
- **Dubbele EAN → 409** `duplicate-ean` (binnen de effectieve catalogus van het huishouden).
- **Fork → 409** `already-forked` als het huishouden de fork al heeft
  (forkedFromProductId-check); fork van niet-GLOBAL → 422.
- **Fork ZONDER EAN** (gebruikersbeslissing): `Product.fork` zet `ean13=null` — de EAN
  hoort bij de GLOBAL-bron; forks staan nooit in de weg van een duplicate-ean-check.
- **PATCH /api/items/{id} (slice 3e, vooruitbeslist)**: expiryDate mag handmatig
  overschreven worden (etiket-aflezing); indien niet gegeven → herberekenen uit de
  bewaarregel.

## Sleutel-infrastructuur (slice 3c)

- `tools/generate-dev-jwt-keys.mjs` genereert een DEV-only RS256-keypair naar
  `tools/dev-jwt-keys/{private,public}.pem` + `dev-jwt.env` (single-line base64-DER,
  compose-vriendelijk). Compose: auth-service + inventory-service laden `dev-jwt.env`
  via `env_file` → `JWT_PRIVATE_KEY_PEM` (auth tekent) / `JWT_PUBLIC_KEY_PEM` (inventory
  decodeert, fail-fast bij ontbreken).
- Test-default public key staat in test-`application.yml` (niet-vertrouwelijk dev-public-key).
- **Nog te doen (slice 3g of fase-afsluiting):** api-gateway moet dezelfde publieke key
  gebruiken voor zijn JWT-filter; compose-entry voor de gateway ontbreekt nog (env_file).

## Volgende stap

**Fase 3 is afgerond.** Volgende fase (spec §6-faseplan): fase 4 = recipe-service
(recepten, AI-receptgeneratie met rule-based fallback, /admin-recepten) — of, afhankelijk
van de orderingkeuze: fase 5 (notification-service + mail/QR) of fase 6 (readiness-gate).

**Ontwerpschuld (bewust opgeschoven):**
- PUT /admin/products/{id} (GLOBAL product wijzigen): immutable domein zonder
  update-semantiek — toevoegen wanneer de use-case het vraagt (spec §4.2).
- `Product`-`ean13`-validatie: alleen 13 cijfers, géén check-digit (de seeds hebben wél
  echte checkdigits — de domeinlaag blijft per spec simpelijk).
- PATCH-items: `relocateTo` berekent expiry vanaf `today` (na verplaatsing) — een
  verouderde handmatige expiry blijft bestaan tot de gebruiker opnieuw patcht (bewust:
  handmatige overschrijving wint totdat locatie verandert).
- Recipe-menu/shopping-list-services zijn nog scaffolds — fase 4+ bouwt ze uit.

## Fase-3-afsluiting (slice 3k, meetresultaten)

- **Tests**: volledige reactor `mvn verify` groen; inventory 126 tests (slices 3a-3j:
  domein 29 + persistentie 12 + security 10 + catalogus 12 + items 13 + waste 4 +
  admin 8 + scheduler 3 + internal 4 + cache 7 + seeds 2 + smoke 1 + arch 3...), auth 78,
  gateway 7. Spotless groen.
- **Compose + seeds**: inventory-service draait met 90 GLOBAL-seeds (`SEED_PRODUCTS=true`,
  idempotent via findGlobalByEan13), health UP.
- **E2E** (`tools/seed-generator/e2e-check.mjs`, RS256-JWT met dev-private key):
  health 200, catalog 200 (total=90), USER→admin 403, ADMIN→admin 200,
  intern zonder secret 404 / met secret 200 — alle 8 checks OK.
- **Bug gevonden + gefixt during afsluiting**: dubbele `inventory:`-key in de main
  application.yml → SnakeYAML-crash alleen in de draaiende app (test-yml shadowt; §8.39).
  Compose-start is de enige waarheid voor main-config.
- **Dev-secret**: `INTERNAL_SHARED_SECRET=dev-internal-secret` in beide compose-files
  (NOOIT in prod; module-compose heeft dezelfde entry).


