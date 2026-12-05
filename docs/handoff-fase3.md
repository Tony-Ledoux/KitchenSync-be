# Handoff — Fase 3 (inventory-service)

> Live bijgewerkt per afgeronde slice. Doel: een volgende sessie (of mens) kan
> hier zonder contextverlies verder werken. Laatst bijgewerkt: start fase 3, slice 3a.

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
| 3c | Security: RS256-JWT, ROLE_ADMIN, X-Household-Id ↔ hh-claim, RFC-7807 | ⏳ volgende | — |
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

## Volgende stap

Slice 3c: security-laag — RS256-JWT-decode (public key uit config, sleutels delen met
auth-service via env), ROLE_ADMIN-claim → ROLE_-authorities, X-Household-Id-header ↔
hh-claim validatie, ApiExceptionAdvice (RFC-7807) + ForbiddenLocationException→422.

**Ontwerpschuld (bewust opgeschoven):**
- `Product`-`ean13`-validatie: alleen 13 cijfers, géén check-digit (seeds gebruiken echte
  EAN's maar de domeinlaag blijft per spec simpelijk).
- `restore()`-methods zijn nodig voor de Mongo-adapter (slice 3b) — die komt dus daarna.


