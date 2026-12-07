# AGENTS.md — KitchenSync back-end

Context voor AI-agents die aan deze repo werken. **Lees dit bestand + `docs/kitchen-sync-spec.md` vóórdat je codeert.** Dit bestand is de bron van waarheid voor conventies; de spec is de bron van waarheid voor gedrag en architectuur.

## 1. Wat is KitchenSync?

Back-end voor huishoudelijk voedselbeheer: voedselinventaris met houdbaarheidsdata en bewaarregels, AI-weekmenu's (rekening houdend met wie er aanwezig is), real-time boodschappenlijsten, afvalhistoriek en vervalnotificaties. De mobile app is een apart project; deze repo bevat uitsluitend de back-end.

## 2. Architectuur in één oogopslag

```
api-gateway :8084 (Spring Cloud Gateway — JWT, rate limiting, routing, SSE passthrough)
  ├── auth-service            :8080  Identity & Household   PostgreSQL auth_db
  ├── inventory-service       :8081  Food Catalog + Inventory MongoDB inventory_db
  ├── recipe-service          :8082  Recipe                 MySQL recipe_db
  ├── menu-service            :8083  Menu                   MySQL menu_db
  ├── shopping-list-service   :8085  Shopping List          PostgreSQL shopping_db
  └── notification-service    :8086  Notifications          stateless (SMTP → Mailpit in dev)
```

- Volledige context map, API-contracten en datamodellen: `docs/kitchen-sync-spec.md`
- Communicatie tussen services: **directe REST** + `X-Internal-Secret`-header op interne routes (`/internal/**`). Geen message broker.
- Real-time (boodschappenlijst): **SSE**.

## 3. Stack (vastgelegd — niet zomaar wijzigen)

| Component | Versie | Waarom |
|---|---|---|
| Java | **21** (toolchain) | LTS; Boot 4.1 ondersteunt 17–26 |
| Spring Boot | **4.1.x** | OSS-support tot 31 jul 2027 (spec §11) |
| Spring Cloud | **2025.1 (Oakwood)** | Enige train voor Boot 4.0/4.1 |
| Lombok | via Boot-BOM (**1.18.x**, JDK 17–27) | Zie §6 Lombok-regel |
| Docker base | `eclipse-temurin:21-jre` | Multi-stage build |
| DB-images | `postgres:18`, `mysql:8.4`, `mongo:8.0` | Gepind, **nooit `latest`** |

**Belangrijk voor gateway-code (Boot 4 / Cloud 2025.1)**: de starter heet `spring-cloud-starter-gateway-server-webflux` (oud: `spring-cloud-starter-gateway`) en de property-root is `spring.cloud.gateway.server.webflux.*` (oud: `spring.cloud.gateway.*`). Oude tutorial-voorbeelden binden **stil niets**.

## 4. DDD-pakketstructuur (verplicht per service)

```
com.kitchensync.<context>.
├── domain/         ← entities, value objects, domain events, repository-INTERFACE'S.
│                      Zuiver: geen Spring-, geen JDBC-, geen HTTP-imports.
├── application/    ← use-cases, DTO's, mappers, engine-/strategie-selectie
├── adapter/
│   ├── in/         ← REST controllers, event handlers
│   └── out/
│       ├── persistence/  ← Spring Data implementaties van repository-interfaces
│       └── clients/      ← HTTP-clients naar andere contexts (contract-first)
```

**ArchUnit-regels** (worden geforceerd door `ArchitectureTest` per service — mag nooit faalbaar gemaakt worden):

1. `domain` mag niet importeren uit `application` of `adapter`
2. `application` mag niet importeren uit `adapter`
3. `adapter.in` mag niet direct naar `adapter.out` (alleen via `application`)
4. Tenant-isolatie: repositories filteren altijd op `householdId`

## 5. Werkwijze (shift-left)

1. **Context-first**: lees deze file + de relevante spec-sectie (§§) voordat je codeert. Geen code zonder begrip van het betreffende bounded context.
2. **Test-first binnen een verticale snede**: domein-tests (pure JUnit) vóór implementatie; Testcontainers-integratietests vanaf de eerste feature. "Later testen" is verboden.
3. **Eén fase = één afsluitbaar resultaat**: service bouwt, test groen, docker-image draait.
4. **Na elke fase**: `mvn verify` (tests + ArchUnit + spotless:check) vóór commit; review van de diff.
5. **Geen blinde trust op eigen output**: new dependencies worden niet stilzwijgend toegevoegd (motivering in commit-boodschap); Lombok/Boot/Gateway-versions volgen de BOM.
6. **VERPLICHT — werk `docs/ai-use.md` bij vóór de fase-commit** (geen uitzonderingen, de gebruiker hoeft dit niet te herinneren):
   - Voeg een sectie toe/aanpassen voor de afgeronde fase: wat de agent deed, welke valkuilen/leses opdeden (→ook AGENTS.md §8 aanvullen), welke keuzes de gebruiker stuurde.
   - Werk §6 (eerlijke beperkingen) bij als de status wijzigt (bijv. readiness-score, "nog open"-items).
   - De commit-boodschap van de fase bevat beide: code + ai-use-update.
   - Reden: dit project is een schoolopdracht waarbij "beschrijving agentic AI-gebruik" een afleverbareis is; het document moet live meegroeiën, niet achteraf reconstruction.

## 6. Conventies

### Java / build
- Maven **wrapper** (`mvnw`) — geen geïnstalleerde Maven nodig. JDK 21 toolchain in parent POM.
- **Spotless** (google-java-format, 4-spaces) — `mvn spotless:apply` voor commit; `spotless:check` hoort in CI.
- **Lombok-regel**: versie via Boot-BOM; `annotationProcessorPaths` expliciet geconfigureerd in `maven-compiler-plugin` (default-compile én default-testCompile). Nooit een Lombok-version handmatig pinnen. Nooit `@Data` op entities; domein-entities krijgen handgeschreven gedrag.
- Naamgeving: kebab-case modules, `PascalCase` klassen, `com.kitchensync.<context>.<laag>`.

### API / HTTP
- **Auth-model**: alle endpoints vereisen een geldig JWT, behalve register/login/invite-accept (geen identificatie bekend) en `/internal/**` (service-to-service, `X-Internal-Secret`).
- Fouten: RFC-7807-problem+json met `code`, `detail`, `householdId` waar relevant.
- Caching hoort in `adapter.out` (Caffeine, TTL 300s configurable via `CACHE_TTL_SECONDS`), **nooit in het domein** (spec §5.4).

### Tests
- Unit: JUnit 5 + Mockito; domein-tests zonder mocks van eigen domein.
- Integratie: **Testcontainers** (PostgreSQL/MySQL/MongoDB-modules) per service, vanaf eerste feature.
- `LlmClient` is een port met stub — prompts worden gecommit als template-bestand + example in test.

### Git
- Conventional commits: `feat:`, `fix:`, `test:`, `docs:`, `chore:`, `refactor:`.
- Kleine commits; geen "everything"-commits. Geen `--force` op `main`.

## 7. Commando's

```powershell
# Build + test + formatters-controlle (vanaf repo-root)
.\mvnw.cmd -q verify

# Slechts één module testen
.\mvnw.cmd -q -pl auth-service test

# Format toepassen
.\mvnw.cmd -q spotless:apply

# Hele stack lokaal opstarten
docker compose up -d --build

# Seed-generator (eenmalig, optioneel — zie docs/project-doc.md §2)
node tools/seed-generator/generate.mjs
```

## 8. Valkuilen (uit onderzoek — niet opnieuw ontdekken)

1. **Gateway-artefact/property-namen** zijn gewijzigd in Cloud 2025.1 (zie §3). Oude `spring.cloud.gateway.routes:` blokken binden stil.
2. **Lombok + JDK 23+**: zonder expliciete `annotationProcessorPaths` draait de processor niet ("Symbol not found" op alle gegenereerde methoden).
3. **Compose-healthchecks**: zonder `depends_on: condition: service_healthy` sterven Spring-services bij de eerste start (DB initialiseert trager). Altijd healthcheck + depends_on.
4. **`latest`-images** zijn verboden: reproduceerbaarheid is een agent-readiness-criterium én voorkomt verrassende major-upgrades.
5. **Tenant-lek**: elke query buiten de household-scope is een bug. ArchUnit-dekking + een expliciete isolatietest per repository.
6. **Boot 4.0.x** is OSS-EOL per 31 dec 2026 — wij draaien 4.1.x; bump nooit naar 4.0.x.
7. **Testcontainers ≤ 1.21.3 faalt tegen Docker Desktop 4.99 / Engine 29** (cryptische 400 op de npipe, "Could not find a valid Docker environment" terwijl `docker info` werkt). Fix: testcontainers 1.21.4+.
8. **Fase-1 test-`application.yml` exclusen de JPA-autoconfiguraties** (smoke-test zonder DB). Zodra een module Testcontainers/JPA gebruikt, die exclusions weghalen — de "Exclusions"-sectie in de condition-report (`--debug`) is de eerste plek om te kijken.
9. **springdoc**: `/v3/api-docs.yaml` is een zusterpad van `/v3/api-docs/**` — security-matchers moeten het expliciet noemen ( Anders 401). Boot 4 = Jackson 3: `tools.jackson.*`, YAML met `YAMLMapper`.
10. **Poort-conflict met vergeten compose-containers**: health-checks "groen" op de verkeerde app (404's op nieuwe endpoints). Controleer met `Get-NetTCPConnection -LocalPort <port>` wélk proces luistert.
11. **Mockito op JDK 21+**: de inline-mock-maker mag niet meer zelf attachen (deprecation-warning, straks fout). Fix zit in de parent POM: `maven-dependency-plugin:properties` + surefire `-javaagent:${org.mockito:mockito-core:jar}`.
12. **PowerShell + HTTP-downloads**: `Invoke-WebRequest .Content` is een `byte[]` — opslaan via `[IO.File]::WriteAllBytes`; `Out-File -Encoding utf8NoBOM` bestaat niet in PS 5.1 en een string-write schrijft getallen-reeksen.
13. **Boot 4: Flyway-autoconfiguration zit in `spring-boot-flyway`**, niet in `flyway-core` — alleen `flyway-core` toevoegen doet *stil niets* (geen migratie, geen fout). Plus: Flyway 10+ splitst DB-support in aparte modules (`flyway-database-postgresql`).
14. **Boot 4 RestTestClient-API is smaller dan MockMvc-gevoel**: geen `expectBodyList(Class)` (gebruik `expectBody(ParameterizedTypeReference)`) en geen `isConflict()` (gebruik `isEqualTo(HttpStatus.CONFLICT)`). De jar met de interface zit in `spring-test` — `javap` is de snelle bron van waarheid.
15. **RestTestClient stuurt de Authorization-header ongewijzigd**: zelf `"Bearer " + token` zetten; een kaal token geeft een still 401 ("did not find bearer token" in de security-DEBUG-log — de wiretap toont de header zónder prefix).
16. **Stale compile na spotless/edit**: een `java.lang.Error: Unresolved compilation problem` in een 500/401-spoor is vaak een verouderde class, niet een autorisatie-bug. Eerste refuge: `clean test`. (Ook: spotless verwijdert "unused" imports — een later toegevoegde regel die `Instant` opnieuw gebruikt faalt dan op compile.)
17. **`@Convert` werkt alleen op het échte veldtype**: een `AttributeConverter<List<String>, String` op een `String`-veld is een passthrough. Entity-veld moet `List<String>` zijn.
18. **Surefire-argLine overschrijft losse `-D`-properties niet voor profile-flags**: een Maven-profile die een system property doorzet, moet dat via surefire `<systemPropertyVariables>` doen — niet via `<properties>`.
19. **`@kodus/agent-readiness` hangt zonder `--no-web`**: de CLI start een web-dashboard en blokkeert (ook in `--format json`-scripts; CI-commands sterven op een timeout). Altijd `--no-web` meegeven in scripts/workflows.
20. **Node-scripts met `#`-header commentaren parseren niet** (ESM): `# Agent-readiness …` op regel 1 = `SyntaxError: Invalid or unexpected token`. Gebruik `//`. Bijkomend: verzonken niet-ASCII (…, —, §, ') in `.mjs`-bestanden gaf dezelfde cryptische fout — houd tool-scripts ASCII-only of controleer met `node --check`.
21. **Mockito: `spy()` mag niet op een mock** ("Please don't pass mock here"): spy een échte instantie of tel simpelweg de calls op de mock zelf (`verify(mock, times(n))`) — voor cache-bewijs is dat identiek.
22. **Gateway-route-predicates moeten spec-paden dírect dekken**: `/invites/accept` (spec §4.1) viel buiten `/api/invites/**` — de open poort was dus onbereikbaar via de gateway. Nieuwe endpoints: predicate ↔ controller-pad letterlijk vergelijken.
23. **JAVA_HOME kan op JDK 17 staan terwijl het project JDK 21 vereist**: de wrapper faalt dan met "JAVA_HOME is set to an invalid directory" of compile-errors. Zet per shell: `$env:JAVA_HOME="C:\Program Files\Eclipse Adoptium\jdk-21…"`.
24. **Expiry-tests checken op het verkeerde moment**: `isUsableAt(issueMoment)` is true ook al is het token intussen verlopen — assert tegen `Instant.now()`, niet tegen het issue-moment.
25. **Top-level `${ENV:default}` in application.yml is een circular reference**: `CACHE_TTL_SECONDS: ${CACHE_TTL_SECONDS:300}` resolved de property op zichzelf → `PlaceholderResolutionException` bij elk beans-creation-pad (app crasht pas bij start, niet bij compile/test). Gebruik een eigen property-root (`auth.cache.household-check-ttl-seconds: ${CACHE_TTL_SECONDS:300}`) — de env-var blijft de override.
26. **Spring 7 (Boot 4.1) hernoemt/veroudert API's stickend**: `HttpStatus.UNPROCESSABLE_ENTITY` is deprecated → `UNPROCESSABLE_CONTENT` (RFC 9110-hernoeming; waarde 422 ongewijzigd). `ProblemDetail` heeft géén `getProperty(String)` — alleen `getProperties()` (een Map). En `ProblemDetail.forStatusAndDetail(...)` laat `type` op `null` staan (de serializer voert `about:blank` in op de wire) — assert er niet op.
27. **Spring Security 7: `AbstractJwtAuthenticationToken` bestaat niet meer**. Voor een `instanceof`-check op JWT-authenticatie: `JwtAuthenticationToken` (`getToken()` is geërfd van `AbstractOAuth2TokenAuthenticationToken<Jwt>`). Snelle waarheid: `javap` op de `spring-security-oauth2-resource-server`-jar.
28. **`@ConfigurationProperties` met setter-binding bound PAS na de constructor**: config-gedrag in een constructor ziet de properties nog leeg. JwtTokenIssuer laadde/geneareerde zijn keypair in de constructor → `JWT_PRIVATE_KEY_PEM` werd stilzwijgend genegeerd (altijd een ephemeral keypair, ook al stond de env er). Fix: `@PostConstruct`-methode (JwtTokenIssuer.initKeys); bewaking: `JwtTokenIssuerKeyConfigTest` plant een keypair in via `@DynamicPropertySource` en verify't het uitgegeven token ermee.
29. **Boot 4.1.3 + Boot 4 Mongo-starter: ALLE externe property-bronnen voor `spring.data.mongodb.*` worden genegeerd** (gemeten): de yml-placeholder-default (`mongodb://localhost:27017/...`) wint steeds, ook al staan `-Dspring.data.mongodb.uri`, `--spring.data.mongodb.uri`, `SPRING_DATA_MONGODB_URI`, `SPRING_APPLICATION_JSON`, externe `spring.config.location` en `/app/config/application.properties` allemaal in de environment — de driver-log toont telkens `hosts=[localhost:27017]` en de app crasht op `auto-index-creation`. Tests zijn hier niet gevoelig voor (`@DynamicPropertySource`/`@TestPropertySource` binden wél). Workaround ( werkend, compose-bewezen): `MongoClientUriCustomizer` leest `MONGO_URI` rechtstreeks via `System.getenv` (compose zet die env-var), met fallback op de property voor Testcontainers. Waarom de ConfigData-binding faalt is nog niet opgelost (volgende sessie: ConfigData-volgorde van genestte-yml-keys met placeholders; zie docs/project-doc.md §4).
30. **Poort-mapping ≠ connectiviteitsprobleem**: twee compose-mongo's op poorten 37017/37018, elk met eigen data, bereikbaar via `localhost:<poort>` — de poort-"translation" werkt naar behoren (Node-driver-probe: schrijfacties landen in de juiste instantie). Check bij Mongo-connectiviteitsfouten daarom eerst de driver-log (`hosts=[...]`), niet Docker-poorten.
31. **MongoClientSettingsBuilderCustomizer-order is niet obvious**: Boot's eigen `StandardMongoClientSettingsBuilderCustomizer` (die de connection-details-URI toepast) heeft een mutable order-veld met default **0**. Een eigen customizer met `@Order(0)` (of lager) wordt nadien overschreven — gemeten faal. Fix: `@Order(Ordered.LOWEST_PRECEDENCE)` zodat je na de standard-customizer draait. Ook: `System.getenv`-lezen in een customizer is in tests lastig te mocken — houd het lees-pad in een package-private overridable methode (MongoClientUriCustomizerTest subbed die).
32. **Docker-build-cache liegt niet, jouw compose-wel**: een `docker compose up -d` na een compose-wijziging recreeert de container niet altijd met verse env; en een onderbroken `up` laat containers in "Created"-status achter. Bij twijfel: `docker compose up -d --force-recreate <service>` + `docker exec <c> printenv <VAR>` vóórdat je concludeert dat de code faalt.
33. **Mongo `Query.addCriteria` na `new Query(orCriteria)` laat de toegevoegde criteria stilzwijgend vallen**: `new Query(effectiveCriteria(...))` + `query.addCriteria(Criteria.where("ean13").is(ean))` negeerde de EAN-filter — elke EAN gaf het eerste effectieve product terug (gereproduceerd in EanFilterReproTest). Fix: alle criteria in één `new Criteria().andOperator(effective, extra)`-samenstelling + `Query.query(...)`. Lessie: een filter-test moet een NEGATIVE case bevatten (andere waarde → leeg), niet alleen presence/absence — de bestaande `eanLookupIsScopedToEffectiveCatalogue` miste dit.
34. **`@AuthenticationPrincipal` levert de principal (het `Jwt`-object), niet de `JwtAuthenticationToken`**: een controller-parameter van type `JwtAuthenticationToken` is stil null → NPE in de helper (`getToken()` op null). Gebruik `@AuthenticationPrincipal Jwt jwt` + `jwt.getClaimAsString("hh")` / `jwt.getSubject()`.
35. **Token-subs in API-tests moeten UUID's zijn**: inventory mapt `sub → UUID.fromString(...)`; een niet-UUID-sub (`"u-a"`) geeft een still 400 bad-request via de IllegalArgumentException-advice — easy to miss omdat de status codes (400 i.p.v. 401) alsof de request zelf fout is.
36. **Test-classpath shadowt main-configs**: `api-gateway/src/test/resources/application.yml` (fase-1 smoke) wint van `src/main/resources/application.yml` in een `@SpringBootTest` — routes zijn dan stil-leeg. Wil je de MAIN-config testen (gateway-predicates), lees het bestand dan rechtstreeks van schijf (`src/main/resources/application.yml` + `YamlPropertySourceLoader`) i.p.v. via de test-context.
37. **`YamlPropertySourceLoader` bewaart `- Path=/admin/**` als één CharSequence** `"Path=/admin/**"` — géén geneste Map en géén geflakte `.Path`-key. Parsing: `"Path="`-prefix strippen + op komma's splitsen. En: de `Binder` weigert een private nested record ("elements were left unbound"); `Bindable.map(...)` bestaat niet in Boot 4.1.
38. **Security-tests met 404-ankers verouderen per slice** (tweemaal gemeten: 3e en 3g): een test die "404 = door de security-laag" asserteert, faalt zodra de slice die controller toevoegt. Bij elke nieuwe controller: de betreffende security-assertie bijwerken naar 200 (of een pad kiezen zonder controller).
39. **Een dubbele key in de MAIN application.yml is onZichtbaar voor tests** (gemeten, fase 3k): `inventory:` twee keer in `src/main/resources/application.yml` (gevolg van een eerdere edit) → SnakeYAML "while constructing a mapping"-crash **alleen in de draaiende app**; de tests bleven groen omdat `src/test/resources/application.yml` de main-yml shadowt op de test-classpath. Lessie: een compose-start is de enige waarheid voor de main-config — bij YAML-wijzigingen altijd `docker compose up` vóór "groen" melden. (Verwant aan §8.36, daar draait het omgekeerd: main-config testen.)
40. **Node `createSign().sign()` wil een PRIVATE KeyObject**: `createPublicKey(privPem)` op een private-key-PEM geeft een public KeyObject terug → `ERR_CRYPTO_INVALID_KEY_OBJECT_TYPE`. Gebruik `createPrivateKey(privPem)` (of laat Node de PEM-string zelf parsen).
41. **Flyway MySQL-artefact heet `flyway-mysql`** (niet `flyway-database-mysql` — die naam bestaat niet; PostgreSQL heet wél `flyway-database-postgresql`, vandaar de verwarring). De Boot-BOM managed `flyway-mysql`; een verzonnen artefactnaam geeft een POM-buildfout ("dependencies.dependency.version missing" — fail-fast, maar de juiste naam niet voor de hand liggend). Zie §8.13 voor de Flyway-split in het algemeen.
42. **Hibernate 7 (Boot 4.1) aggregate-tuples zijn fragiel**: `select avg(r.score), count(r) from …` met een lege resultset gaf een `Object[1]` i.p.v. `Object[2]` terug (gemeten, slice 4b) → `ArrayIndexOutOfBounds` in de adapter. Fix: de ruwe kolom selecteren (`List<Integer> scoresByRecipeId`) en in Java aggregeren. Lessie: bij 2-kolomige aggregaten liever geen tuple-mapping; een lijst + Java-aggregatie is trivial en onfeilbaar.
43. **Een ontbrekende `java.util.List`-import in een Spring Data-interface gaf géén compile-fout maar `NoClassDefFoundError: List`** (SimpleName, zonder package) bij runtime-reflection op de repository-methods (`ReactiveWrappers.usesReactiveType`) — het gebroken .class overleefde een incremental build. Verwant aan §8.16 (stale compile). Eerste refuge: import checken + `clean test`.
44. **`/error`-forward moet `permitAll` zijn in elke security-chain** (gemeten, slice 4c): een unmapped pad (nog geen controller) forwardt naar `/error`; `AuthorizationFilter` heeft `filterErrorDispatch=true` → anonieme 404's kregen **401** i.p.v. 404. Symptoom: security-tests met "404 = door de security-laag" falen met 401. Fix: `.requestMatchers("/error").permitAll()` vóór de `/internal/**`-matcher. Verwant aan §8.38 (404-ankers verouderen) — maar dit is een échte chain-fout, geen verouderde test.
45. **`WebClientRequestException` heeft een `null`-message**: de URL van de gebouwde request zit in de reactor-checkpoint-log (`Request to GET <url>`), niet in de exception-message. Test een WebClient-base-url dus niet met `hasMessageContaining` maar vang de `ClientRequest.url()` af met een `ExchangeFilterFunction` (zie recipe-service `WebClientConfigTest`).
46. **Edit-tool kan een pom.xml beschadigen als de parameterstructuur klopt maar de content niet**: twee opeenvolgende edits repliceerden regels in `recipe-service/pom.xml` (gerepliceerde `<parameter=oldString>`-regels). Lessie: na elke pom-edit het gewijzigde bereik `read`en vóór de build; een kapotte POM faalt pas op de Maven-POM-parse (build-start), niet op de editor.
47. **WebClient-singleton-patroon is verplicht voor élke service-tot-service call** (gebruikersbeslissing, slice 4c): één `WebClient`-bean per downstream-service in een `WebClientConfig` (`adapter.out.clients`), base-url uit config (env-var met compose-hostname-default), constructor-injectie in de clients die hem nodig hebben. De `X-Internal-Secret`-header hoort per-request in de adapter (niet in de config). Alleen de `spring-webflux`-library (geen starter — de app blijft servlet-MVC). Recept: recipe-service `WebClientConfig` + `WebClientConfigTest`. Fase 5 (menu/shopping-list) volgt hetzelfde patroon.
48. **Gedeelde Testcontainers-MySQL lekt tussen testklassen** (gemeten, fase 4d): een `@BeforeEach`-seed in een API-test (bv. een GLOBAL recept) brak bestaande adapter-tests die op een schone state assertten (tags/counts/slices). Fix: `@AfterEach`-cleanup ná elke test — niet alleen vóór. Lessie: nieuwe API-tests op een **gedeelde** container moeten hun eigen state opruimen, ook al "maken ze alleen eigen data".
49. **Tweede bean van hetzelfde type in tests = NoUniqueBeanDefinitionException** (gemeten, fase 4f): een app-stub (`StubClientConfig` op profiel `stub-clients`) plus een test-stub via `@TestConfiguration` → "expected single matching bean but found 2". `@ConditionalOnMissingBean` op een `@Profile`-config wist de test-stub níét. Fix: `@Primary` op de test-stub. Lessie: test-stubs die een bestaande bean-type vervangen moeten `@Primary` krijgen of de app-stub uitschakelen.
50. **Security 7: een buiten-de-chain filter mag de SecurityContext NIET vullen** (gemeten, fase 5-slice 0): `SecurityContextHolderFilter` laadt aan het begin van de chain een verse (lege, stateless) context en overschrijft daarmee stilzwijgend een authenticatie die een FilterRegistrationBean-filter (orde < de chain) zette → 403 ondanks geldige headers. Fix: de filter INSIDE de chain zetten via `.addFilterBefore(..., AnonymousAuthenticationFilter.class)`.
51. **Security 7 default-entry-point is 403, niet 401** (gemeten, fase 5-slice 0): zonder `oauth2ResourceServer`-config (of een andere entry point) geeft een niet-geauthenticeerde request een 403. Spec §4.7 wil "geen geldige auth → 401". Fix: expliciete `HttpStatusEntryPoint(HttpStatus.UNAUTHORIZED)` via `.exceptionHandling(...)`.
52. **Een 403 via `sendError` forwardt naar `/error` en de ERROR-dispatch kan de 403 overschrijven** (gemeten, fase 5-slice 0 — subtielere variant van §8.44): `AccessDeniedHandlerImpl` stuurt `sendError` → forward naar `/error`; de chain draait op de ERROR-dispatch opnieuw maar `OncePerRequestFilter`s (GatewayClaimsFilter) slaan die over → anonieme `/error` → entry-point-401 **overschreef de oorspronkelijke 403** (symptoom: USER op `/admin/**` gaf 401 i.p.v. 403). Fix: `.requestMatchers("/error").permitAll()` — ook in een chain zónder resource-server.
53. **Boot 4.1's BOM beheert `com.nimbusds:nimbus-jose-jwt` niet meer direct** (gemeten, fase 5 gateway): een kaal `nimbus-jose-jwt`-artefact zonder versie geeft een POM-read-fout ("dependencies.dependency.version missing"). Fix: `org.springframework.security:spring-security-oauth2-jose` (BOM-managed) toevoegen — dat trekt nimbus transiatief aan. Lessie: §8.41-patroon (verzonnen/niet-beheerde artefactnaam) geldt ook voor transiatief beschikbare libs.
54. **Spring 7's reactive mock-API is smaller dan de MockMvc-console** (gemeten, fase 5 gateway): `MockServerHttpRequest.get(...)` geeft `BaseBuilder<?>` (geen `MockServerHttpRequest`), `.header(...)` chain't op de builder, en `MockServerWebExchange.from(BaseBuilder)` bestaat — maar `.mutate().response(...)` op een MockServerWebExchange geeft een `ServerWebExchange` terug (geen mock). Snelle waarheid: `javap` op de `spring-test`-jar (§8.14-patroon).
55. **Een commentaar-regel zonder `#` in de MAIN application.yml crasht alleen de draaiende app** (gemeten, fase 5 e2e): twee commentaar-regels in `recipe-service/src/main/resources/application.yml` hadden geen `#`-prefix → SnakeYAML probeerde ze als mapping-waarden te parsen → "mapping values are not allowed here" bij app-start. De tests bleven groen (§8.36/§8.39-patroon: test-yml shadowt main-yml). Lessie: valideer elke main-yml met een echte parser (SnakeYAML-fragment in `.m2` + `java YamlCheck.java`) vóórdat je "groen" meldt — visual scan is te zwak.
56. **Auth-service:RS256-decode + gateway-headers naast elkaar = dubbele auth-route die breekt** (gemeten, fase 5 e2e): zolang `SecurityConfig` nog `oauth2ResourceServer` regsette, werd de bearer-filter EERST in de chain draaid en de GatewayClaimsFilter-pass omzealt; headers-only-request's kregen 401 (geen bearer → geen authenticatie; de header-auth die de filter zette werd door de resource-server-entry-point overschaduwd in authorisatie). Fix (gebruikersbeslissing): auth-service is alleen nog ISSUER — `oauth2ResourceServer` + `jwtDecoder` + `jwtAuthenticationConverter` verwijderd, controllers gebruiken `@AuthenticationPrincipal UUID userId` (principal = UUID uit de header-filter), entry point expliciet 401 (§8.51-patroon). Lessie: één auth-pad per service; de issuer mag niet ook decoder.
57. **Notification-service miste `INTERNAL_SHARED_SECRET` in compose** (gemeten, fase 5 e2e): zonder die env is de `InternalSecretFilter` fail-closed (alles 404) → de invite-mail van auth-service kwam nooit aan (404 op POST /internal/emails/invite; best-effort gelogd, invite blijft geldig). Symptoom: Mailpit leeg ondanksOK invite-aanmaak. Lessie: elke service met een secret-guard moet de env in compose hebben — check per service (`printenv`).
58. **Menu- en shopping-list-weekstart-defaults wijken af** (gemeten, fase 5 e2e; **opgelost dec 2026**): menu generate default was `nextMonday()` (maandag van de komende week), shopping-list default `previousOrSame(MONDAY)` (maandag van deze week) → `/internal/menus/active` 404 → lijst-generatie faalde. Fix (gebruikersbeslissing): BOTH aligned on `previousOrSame(MONDAY)` (menu `WeekStarts.thisWeekStart()`), e2e-weekStart-doorgeefremoved — default-pads end-to-end bewezen. Lessie: shared defaults between services SHOULD live in one place or at least be explicitly aligned in tests; a "default" that is implicitly different per service is a distributed bug.
59. **WebClient `.retrieve()` gooit een 404 door als exception** (gemeten, fase 5 e2e): `HttpMenuClient.activeMenu` documenteerde "404 → null" maar deed dat niet — de 404 van menu-service (geen menu voor deze week) werd een 500 in shopping-list. Fix: `catch (WebClientResponseException.NotFound)` → null. Lessie: een "maps naar null"-contract in javadoc moet in de code staan (of `.onStatus(...)`-mapping).
60. **PowerShell 5.1: `Start-Process -ArgumentList` expandeert GEEN PS-variabelen binnen quotes** (gemeten, fase 5 e2e): `-ArgumentList @("-H", "Authorization: Bearer $token")` stuurde de letterlijke tekst `$token` → de gateway zag geen bearer → 401 "missing-token". Fix: `-EncodedCommand` (base64 UTF-16LE) met een vooraf opgeloste commando-string. Bijkomend: `Receive-Job -Timeout` bestaat niet in PS 5.1 (alleen `-Wait`), en `Start-Job`-runspace-opstart (~1-3s) racet met een SSE-patch — voor SSE-luisteren in scripts: `curl.exe` via `Start-Process`.
61. **Item-create vereist `location`** (gemeten, fase 5 e2e): `validateCreate` gooit "location is verplicht" ook als `productId` gezet is (de defaultLocation van het product wordt NIET overgenomen). De e2e/app moet `location` expliciet meesturen (fallback: `defaultLocation` van het product, anders PANTRY).
62. **De `/error`-permitAll hoort in ELKE security-chain** (gemeten, fase 6 security-review): auth-service was de uitzondering (GEEN `/error`-matcher na de issuer-retrofit) → de 403 van `AccessDeniedHandlerImpl` forwardde naar `/error`, de ERROR-dispatch draaide anoniem → entry-point-401 overschreef de oorspronkelijke 403 (USER op `/admin/**` gaf 401 i.p.v. 403; functioneel geblokkeerd maar semantisch fout). Fix: `.requestMatchers("/error").permitAll()` — zelfde matcher als §8.44/§8.52, maar dan in auth ná de pure-issuer-bouw. Lessie: per-service security-config's divergeren; een nieuwe security-test per service (fase 6: menu/shopping-list/auth-kreeg elk één) dekt dit patroon af — §8.38/§8.44/§8.52 zijn drie varianten van dezelfde forward-fout.
63. **Een `@Value`-property heeft een property-root nodig in de application.yml** (gemeten, fase 6 stack-test): `SeedAdminRunner` leest `auth.admin.email`/`auth.admin.password`, maar die keys stonden níét in `auth-service/src/main/resources/application.yml` → `ADMIN_EMAIL`/`ADMIN_PASSWORD` uit compose werden stilzwijgend genegeerd ("Geen admin-seed geconfigureerd" in de log — de seed was al sinds fase 2 niet aangemaakt; pas zichtbaar in de stack-test, niet in de tests). Lessie: een env-var die alleen in compose staat maar niet via `${ENV:}` in de yml gemapt is, bestaat niet voor de app. Check per service: elke `@Value`-key ↔ yml-mapping.
64. **Nieuwe controllers moeten ook een gateway-route krijgen** (gemeten, fase 6 stack-test): de auth-`AdminController` (`/admin/users`) viel buiten alle bestaande predicates — `/admin/**` routete naar inventory-admin (404). Fix: aparte `auth-admin`-route (`Path=/admin/users/**`) VÓÓR inventory-admin (§8.22-patroon: eerste match wint). Lessie: per-service admin-controllers = per-service admin-routes; de `GatewayRouteTest` dekt nu ook de auth-paden. Dit is de admin-tegenhanger van §8.22 (daar: pad-dekking; hier: route-dekking per controller).
65. **Een WebFlux-gateway valt terug op de whitelabel-errorpage zonder eigen ErrorWebExceptionHandler** (gemeten, fase 6): een unmatched pad (of een fout in een filter) gaf `text/html` whitelabel i.p.v. problem+json. Fix: `GatewayErrorConfig` — een `DefaultErrorWebExceptionHandler`-erfing met routing-override die problem+json schrijft. Drie deelvalkuilen (alleen gemeten): (a) `ServerResponse.ok().body(String)` + `application/problem+json` → `UnsupportedMediaTypeException` (de Jackson-encoder supportt alleen application/json) — schrijf de body zelf via `response.bufferFactory()` + `writeWith`; (b) Boot 4 = Jackson 3: `Jackson2JsonEncoder` faalt op `com.fasterxml…`-classes, gebruik `JacksonJsonEncoder` (verpakt in `EncoderHttpMessageWriter`); (c) `setMessageWriters` laat zich NIET via varargs-injectie vullen — expliciete `List` setten. Lessie: de default-fallback van Spring is een HTML-pagina; een API-service heeft altijd een eigen error-handler nodig (services met security-chain dekken dit grotendeels via de chain + `/error`-matcher; de gateway en chain-lose services niet).
66. **Boot 4: `RestTestClient` is servlet-only en `WebTestClient` wordt niet gecommit-autowired** (gemeten, fase 6): een `@SpringBootTest` op de WebFlux-gateway met `@AutoConfigureRestTestClient` faalt op "No qualifying bean of type WebApplicationContext". Fix-patroon (bestaat al in `ApiGatewayApplicationTests`): `WebTestClient.bindToServer().baseUrl("http://localhost:" + port).build()`; body ophalen via `.returnResult(String.class).getResponseBody().blockFirst()` (geen `getResponseBodyBlock`). Lessie: per stack-type (servlet-MVC vs WebFlux) een andere test-client — check welke de app is vóórdat je de test schrijft.
67. **springdoc heeft twee artifact-families: webmvc vs webflux** (gemeten, fase 6): de gateway (WebFlux) heeft `springdoc-openapi-starter-webflux-api/-ui` nodig — de webmvc-variants conflictteren/met de verkeerde autoconfiguration. Beide families in de parent-BOM pinnen (`springdoc.version`); per-service de juiste family. Lessie: §8.1-patroon (naam-family per stack-type) geldt ook voor springdoc.
68. **Een chain-lose service toont whitelabel op unmatched paden** (gemeten, fase 6 stack-test): notification-service (geen security-chain, alleen `InternalSecretFilter` op `/internal/*`) viel terug op de whitelabel-errorpage. Fix: `@RestControllerAdvice` die `NoResourceFoundException`/`NoHandlerFoundException` mapt naar problem+json (`code: not-found`). Lessie: dezelfde les als §8.65 — elke service die niet volledig achter een security-chain zit, heeft een eigen error-afhandeling nodig.
69. **Een gefaalde Docker-build laat de OUDE image draaien** (gemeten, fase 6): `docker compose up -d --build` na een compile-fout in de build-stage recyclede de container met de vorige (werkende) image — symptoms leken "de fix werkt niet" terwijl de build gewoon faalde. Check bij twijfel: `docker compose build <svc>` EXPLICIT en de build-output lezen (`ERROR … .java`), vóórdat je concludeert dat de code faalt. Verwant aan §8.32 (compose-wel liegt) maar dan aan de build-kant.
70. **Test-reproductie hangt af van de test-orde — forceer de CI-orde bij twijfel** (gemeten, fase 6 CI-test): de seed-lek in `RecipeRepositoryAdapterTest` (→ §8.48) was lokaal onzichtbaar (andere test-orde) en pas in CI rood (`expected: 0L but was: 25L`). Repro-commando: `mvnw test -Dsurefire.runOrder=alphabetical` (de CI-orde). Lessie: een groene lokale suite bewijst NIETS over CI — bij state-lek-verdenking de suite in CI-orde draaien; rood/groen bewijzen met een tijdelijk weglaten van de fix (§8.48-patroon).
71. **Compose verwijst naar gitignored bestanden → verse CI-checkout faalt** (gemeten, fase 6 CI-test): `docker-compose.yml` uses `env_file: tools/dev-jwt-keys/dev-jwt.env`, maar `*.env`/`*.pem` zit in `.gitignore` → `docker compose config` faalde in CI met "env file not found". Fix: CI-stap genereert het dev-keypair (`node tools/generate-dev-jwt-keys.mjs`) vóór de compose-check. Lessie: elke compose-ref naar een gitignored pad moet in CI gegenereerd worden (of de check een dummy-file gebruiken).
72. **GHCR first-push kan "denied" geven op manifest-niveau (transiënt)** (gemeten, fase 6 CI-test): de eerste image-push naar (net aangemaakte) packages gaf `denied` nadat alle layers waren geüpload (permissions-block was correct: `packages: write`); een rerun sloeg wel. De API-toontags waren pas na de rerun zichtbaar (eventual consistency). Lessie: bij een GHCR-"denied" met correct permissions-block EEN rerun proberen vóórdat je naar PATs/secret-store grijpt; documenteer de quirk.

## 9. Waar staat wat?

> **Documenten-structuur (fase 6-eindafsluiting)**: `docs/` bevat precies vier bestanden —
> `kitchen-sync-spec.md` (gedrag), `ai-use.md` (agentic-AI-verhaal), `ubiquitous-language.md`
> (domeintermen) en `project-doc.md` (alles wat over is: dependency-beleid, seed-herkomst,
> security-review, beperking §8.29, slice-historie). De oude handoff-/open-questions-
> bestanden zijn verouderd (alle fasen afgerond) en opgegaan in `project-doc.md` §5.

| Vraag | Antwoord in |
|---|---|
| Gedrag, API-contracten, datamodellen, seeds | `docs/kitchen-sync-spec.md` |
| Domeintermen (ubiquitous language) | `docs/ubiquitous-language.md` |
| AI-gebruik in dit project | `docs/ai-use.md` — **verplicht bij te werken na elke fase** (§5.6) |
| Dependency-beleid, seed-herkomst/licenties, security-review, beperking §8.29 | `docs/project-doc.md` |
| Slice-historie + beslissingen (fasen 1–6) | `docs/ai-use.md` (§§7–10.5) + `docs/project-doc.md` §5 |
| Per-module verantwoordelijkheid | `README.md` per module |

## 10. Fase-afsluiting (checklist — niet overslaan)

Voor je een fase als "afgerond" meldt:

1. `mvn verify` groen (tests + ArchUnit + spotless)
2. Docker-images bouwen + compose-stack draait (ind van toepassing)
3. **`docs/ai-use.md` bijgewerkt** (§5.6): fase-sectie + eventueel §6-beperkingen
4. **AGENTS.md §8** aangevuld met nieuwe valkuilen/leses
5. Diff gecommit (code + ai-use + eventueel AGENTS.md in één commit)
6. Kort rapporteren wat er state is + wat de volgende fase is