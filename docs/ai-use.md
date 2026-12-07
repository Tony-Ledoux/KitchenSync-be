# Agentic AI-gebruik — KitchenSync

> Beschrijving van hoe Agentic AI is ingezet tijdens dit project, conform de
> opdracht-eis "Beschrijving hoe je Agentic AI hebt gebruikt" (mag extern document).
>
> **Laatste update:** fase 3 (inventory-service) **afgerond** — slices 3a–3k:
> domein, Mongo-persistentie, security-laag (RS256 + household-context),
> catalogus-/items-/waste-/admin-API's, expiring-scheduler, cache laag 2 en seeds
> (90 GLOBAL-producten, echte EAN-checkdigits). Volledige verify + compose + e2e
> groen. Zie §9 (fase 2) en §9-bis (fase 3).

---

## 1. Tooling & modellen

| Fase | Tool / Agent | Rol |
|---|---|---|
| **Ontwerp & specificatie** | OpenCode-agent (deze workspace), model via lokale LLM-router | Interactief ontwerp: requirements-analyse, domeinmodel, DDD-architectuur, API-contracten. Zie §2 |
| **OpenAPI-ontwerp (fase 2-voorbereiding)** | OpenCode-agent | Code-first Keuze (springdoc 3.x, per-service docs, OpenAPI 3.1, snapshot-validatie); auth-model vastgelegd (JWT overal behalve register/login/accept + /internal). Zie `docs/openapi/README.md` |
| **Implementatie** | OpenCode-agent (build-mode) | Scaffold genereren, services uitbouwen, tests schrijven, docker-compose, CI-workflows. Zie §3 |
| **Review & debugging** | Subagent-types: `reviewer`, `debugger` | Code-review na wijzigingen; fouten diagnosticeren op basis van logs |
| **Verkenning** | Subagent-type `explore` + `grep`/`glob`/`project-rag` | Codebase oriëntatie bij bestaande code (bijv. het voorbeeld-POC) |
| **Looptijd-AI in de applicatie zelf** | OpenAI-compatibele LLM via `LLM_BASE_URL`/`LLM_API_KEY` | Optionele AI-receptgeneratie en -weekmenu; **altijd met rule-based fallback** (§5) |

---

## 2. Spec-generatie (het ontwerp van dit project)

De volledige specificatie (`docs/kitchen-sync-spec.md`) is **in een interactieve agent-sessie** tot stand gekomen. De agent (OpenCode) werkte in **Plan modus** en doorliep deze stappen:

1. **Opdracht-analyse**: de agent las de schoolopdracht, de voorbeeldrepo (`miverboven/apt-microservice-poc`) en de Agent Readiness-standaard (Kodus), en legde de eisen en scoringsschaal in kaart.
2. **Iteratief ontwerp via question-tool**: de agent stelde gerichte choices (thema, auth-aanvulling, K8s-al-of-niet, eigen inbreng, deadline, domeinmodellering, transport, engine-architectuur…). Elke keuze van de gebruiker werd verwerkt in het volgende ontwerp — het domeinmodel groeide zo organisch mee met de feedback van de gebruiker (o.a. "recepten ≠ menu-items", "DDD per bounded context", "kinderen zonder profiel", "real-time boodschappenlijst", "AI-fallback").
3. **Synthese**: de agent schreef de definitieve specificatie inclusief architectuur, DDD-context map, datamodellen, API-contracten, fallback-strategie, teststrategie, delivery en een expliciete mapping naar de opdracht-eisen.

4. **Iteratie na "vrije" observatie — admin-concept**: de gebruiker mergeerde later het ontbrekende **admin-concept** (globale catalogussen, promotie van privé-entries, rollen). De agent<-gebruiker-loop werkte ook hier weer: de agent voorstelde een scope-model (`GLOBAL | PENDING | HOUSEHOLD`), drie keuzes (admin-plaatsing, review-flow-strengheid, global-wijzigen) werden beslist via gerichte choices, en de spec (v1.1) + dit document werden bijgewerkt. De bestaande datamodellen (`household_id nullable` op recipes) waren hier het bewijs dat het fundament al klaarzat — agent en gebruiker bouwden voort op eerdere modellen i.p.v. ze te vervangen.

5. **Iteratie na "vrije" observatie — caching**: de gebruiker merkte op dat er caching (TTL 300s) zou moeten zijn om duplicate calls te vermijden, met als voorbeeld "wat mag user X uit huishouden Y zien". De agent leidde hieruit een **gelaagde cache-strategie** af (3 lagen: uitgaande client-calls, server-side catalogus, auth-household-check), verwerkte de beslissingen (lagen 1+2+3, TTL + eigen-cache-invalidatie) als §5.4 in de spec (v1.2) en in het faseplan. Opmerkelijk: de gebruiker had het over "caching" in het algemeen; de agent maakte het concreet door de plekken te benoemen waar de DDD-scheiding dwingend maakt (service-to-service calls) — en hield tegelijk de domeinlaag schoon door caching in `adapter.out` te plaatsen.

6. **Iteratie — dependency-audit & Lombok-check**: de gebruiker vroeg of de dependencies van het voorbeeld-POC nog relevant waren en waar upgrade-mogelijkheden zitten. De agent **checkte de EOL-status** (pom.xml'en + actuele support-timelines): het POC draait op Boot 3.1.x + Cloud 2022.0.4 + Java 17 + `latest`-images — allemaal EOL of non-reproduceerbaar. De agent stelde een vaste stack voor (Boot 4.1.x + Cloud 2025.1 Oakwood + Java 21 LTS). De gebruiker bracht daarna de **Lombok-zorg** van de leerkracht in ("problemen met versies boven Java 17"): de agent onderzocht dit en stelde vast dat de bekende Lombok-fouten geen "Java 17+"-problemen zijn maar compatibiliteitskwesties tussen **oude** Lombok-versies en **nieuwe** JDK's/IDE's (`NoSuchFieldError: JCImport.qualid` op JDK 21, de ECJ/VS Code-jdtls-wave van okt-2026); de actuele 1.18.48 (via Boot 4.1-BOM, JDK 17–27) elimineert ze, mits expliciete `annotationProcessorPaths`. Alles vastgelegd als §11 "Dependencies & support-strategie" (spec v1.3), inclusief de bewuste afwijzing van de POC-keuzes.

**Lessen uit de spec-fase:**

- Keuzes die de gebruiker aanlevert ("presentMemberIds per request") waren beter dan wat de agent van tevoren had verzonnen (schedule-engine) → de agent had moeten vragen in plaats van aannames te maken.
- Een feedback-lus (agent voorstel → gebruiker corrigeert → agent verwerkt) leverde een significant scherper domeinmodel dan één-shot generatie.
- **De gebruiker vulde later aan** (admin-governance én caching): de agent paste het model aan via scope-/laag-increment i.p.v. herontwerp — een goed voorbeeld van incrementele agent-sessies boven "greenfield herschrijven".
- **De gebruiker dreef de architectuur aan** ("caching TTL=300s"): een goede agent vertailt een observeerde zorg naar een concreet, gemeten ontwerp (welke lagen, welke keys, welke refresh-strategie, wat caching *niet* raakt) in plaats van "ja, caching toevoegen".
- **De agent verifieerde feiten i.p.v. aannames** (dependency-audit): de gebruiker vroeg of POC-dependencies nog relevant waren; de agent chequeerde EOL-timelines en de Lombok-geruchten van de leerkracht via web research in plaats van uit het hoofd te antwoorden — en legde de afweging (4.1.x i.p.v. 4.2.x) transparant vast in de spec. Dit is een voorbeeld van "agent as research assistant": de gebruiker gaf een zorg, de agent leverde onderbouwde feiten + een beslissing.

---

## 3. Implementatie met agents

Werkwijze per fase (uit het faseplan, zie spec §9):

1. **Context-first**: `AGENTS.md` + `docs/kitchen-sync-spec.md` + per-module README zijn de bron van waaruit de agent werkt. De agent leest de spec voordat het codeert (shift-left: geen prompts zonder context). **In fase 1 bleek dit letterlijk nodig**: de gebruiker onderbrak de eerste scaffold-poging met "moet jij niet eerst je agents.md opzetten?" — de agent had AGENTS.md moeten schrijven vóórdat het codeerde, precies zoals §5 van dit document voorschrijft.
2. **Verticaal snijden**: per fase één afsluitbaar resultaat (service + tests + docker-image draait). De agent werkt per verticale snede in plaats van "eerst alle domeinen, dan alle adapters".
3. **Test-first binnen een snede**: de agent schrijft domein-tests vóór de implementatie (ArchUnit + unit); integration-tests (Testcontainers) vanaf de eerste feature.
4. **Review-lus**: na elke fase draait de `reviewer`-subagent (read-only) over de diff; bevindingen worden verwerkt vóór de commit. De `debugger`-subagent diagnosticeert compose-/test-fouten aan de hand van logs.
5. **Geen blinde trust**: de gebruiker reviewt elke agentsessie; gegenereerde code wordt gecommit na handmatige verificatie (`mvn verify`, docker-compose up, handmatige flows).

**Praktische afspraken ingebakken in AGENTS.md:**

- Domeinlagen-regels (ArchUnit) zijn leidend: code mag geen lagen schenden.
- Elke service draait eigen tests; geen "later testen".
- Nieuwe dependencies worden niet stilzwijgend toegevoegd; motivating in commit-boodschap.
- De LLM-client is altijd een port met stub-mogelijkheid; prompt- templates worden meegedocumenteerd.

---

## 7. Fase 1 — scaffold: wat de agent leerde (eerste geïmplementeerde fase)
Fase 1 was het eerste keer dat de agent code schreef. De experience hierarchy
die hierboven staat, werd in de praktijk getoetst. De belangrijkste lessen:

### 7.1 De valkuilen uit AGENTS.md §8 zijn niet verzinsels — elke kwam voor

| Valkuil | Wat er gebeurde | Lessie |
|---|---|---|
| **Gateway-artefact/property-naam** | `spring-cloud-starter-gateway` bestaat niet meer in Cloud 2025.1; de nieuwe naam (`-server-webflux`) + property-root (`server.webflux.routes`) was niet bekend. Zonder debug had men uren gezocht naar "routes die niet binden". | Nieuwe major-versies = nieuwe namen. Altijd de release notes lezen vóórdat je een voorbeeld-copy-past. |
| **TestRestTemplate verwijderd** | Boot 4 heeft `TestRestTemplate` niet meer in `spring-boot-starter-test`; de compile-failure was cryptisch ("package does not exist"). Oplossing: `RestTestClient` + `@AutoConfigureRestTestClient` + aparte `spring-boot-resttestclient`-dependency. | "Het voorbeeld is 2 jaar oud" ≠ "het werkt nog". Migration guides zijn deel van de toolchain. |
| **Autoconfigure-classnamen verplaatst** | `org.springframework.boot.jdbc.autoconfigure.DataSourceAutoConfiguration` (Boot 4) in plaats van de Boot 3-namen. De smoke-tests faalden tot de juiste FQCNs werden gevonden. | De `spring-autoconfigure-metadata.properties` in de jar is de bron van waarheid, niet de documentatie. |
| **Compose init-scripts** | Eén gedeelde `db-init/`-map draaide beide SQL-bestanden op beide DB-servers → syntax-error. | Per-service mappen (`postgres/`, `mysql/`) is de obvious fix maar niet de obvious eerste gedachte. |
| **Forward 404 schijnt faalt** | De gateway leek niet te forwarden (lege 404). Wiretap + een tijdelijke probe-controller bewezen: de forward **werkte prima**; het was een test-artefact (actuator-paden liggen niet onder `/api/...`). | Meet eerst, oordeel daarna. Een "bug" kan een test-artefact zijn. De probe-controller is verwijderd nadat het diagnostic compleet was. |

### 7.2 De agent leerdeAGENTS.md §8 bijwerken (de "feedback-lus" werkte)

Elke valkuil die de agent tegenkwam, werd **direct** vastgelegd in AGENTS.md §8 zodat de volgende agent-sessie (of een mens) er niet opnieuw tegenaan loopt. Dit is precies het "agent bewaakt zijn eigen werkomgeving"-principe uit §4: de repo wordt intelligentere naarmate de agent er meer van weet.

### 7.3 Wat de agent niet zelf vond (eerlijk)

- **De Dockerfile-approach** (heelde repo copyen i.p.v. module-specifiek) was een workaround nadat de eerste versie faalde; een properere aanpak (module-only build met pre-built parent) is nog een verbeterpunt.
- **De Maven-wrapper bootstrap** was rommelig (handmatige download + properties-bestand); de officiële `maven-wrapper-distribution` was simpeler maar werd pas na falen gevonden.
- **De agent-readiness-score** (37%, Level 1) lag lager dan het doel (L3+). De resterende gaps (CI-tests-detectie, outdated-deps, pre-commit-hooks, API-docs) zijn bewuste fase-6-punten, maar de agent had ze niet ability-aware moeten noemen als "afgerond" — ze zijn nog open.

### 7.4 Hoe de gebruiker de agent stuurde

- De gebruiker onderbrak de scaffold-poging met "moet jij niet eerst je agents.md opzetten?" → de agent had dit zelf moeten doen (context-first, §5.1).
- De gebruiker vroeg om de AI-use-doc bij te werken **voordat** naar fase 2 werd gegaan → documentation is geen nice-to-have maar een deliverable.

---

## 8. OpenAPI-ontwerp + auth-service-fundering (vóór fase 2)

De gebruiker wilde vóór de start van fase 2 eerst nadenken over de OpenAPI-spec. De agent deed onderzoek (springdoc-compatibiliteit met Boot 4.1 → 3.x) en stelde keuzes voor via de question-tool; de gebruiker stuurde aan:

1. **Aanpak**: code-first met springdoc (niet spec-first) — de gebruiker koos dit.
2. **Scope**: per-service documenten, gecommit in `docs/openapi/`.
3. **Formaat**: OpenAPI 3.1, volledig (schema's, security schemes, RFC-7807-errors).
4. **Validatie**: snapshot-test per service in `mvn verify` (drift-detectie).
5. **Auth-model** (corrigeerde het agent-ontwerp): *"geen /public nodig — alles is publiek behalve intern en admin"* en later verpreciseerd: *"alle paden vereisen JWT behalve /internal en paden waar geen identificatie gekend is (accept-invite, register, login)"*. De agent had oorspronkelijk een `/public/**`-zone ontworpen; de gebruiker stuurde dit bij naar een eenvoudiger model. Dit werd verwerkt in spec §2.1/§4.1-§4.7, AGENTS.md, gateway-config en alle module-README's.

**Uitgevoerd** (docs/openapi/README.md = beslisdocument):

- springdoc 3.2.1 toegevoegd (parent `dependencyManagement`, API-starter + UI-starter runtime; `SPRINGDOC_ENABLED`-vlag).
- Auth-service-fundering: domein (User/Household/Membership + repository-ports), DTO's, use-cases, controllers (`/auth/**`, `/api/households/**`, `/admin/**`), SecurityConfig (JWT-plich behalve register/login/accept; `/admin/**` = ROLE_ADMIN), JWT-issuer (RS256, eigen public key als decoder), seed-admin-runner, RFC-7807-advice.
- Snapshot-test `OpenApiSnapshotTest` + eerste `docs/openapi/auth-service.yaml` — groen in `mvn verify`.
- Mockito-javaagent-fix (de gebruiker bracht de officiële JDK 21+-oplossing aan: mockito-core als expliciete `-javaagent` via `maven-dependency-plugin:properties` + surefire `argLine`).

**Nieuwe valkuilen** (→ AGENTS.md §8):

- Testcontainers 1.21.3 faalt tegen Docker Desktop 4.99 (Docker Engine 29) met een cryptische 400-op de npipe; 1.21.4 lost dit.
- Het fase-1 test-`application.yml` exclusen de JPA-autoconfiguraties (smoke-test zonder DB). Zodra Testcontainers binnengaat, móét die exclusion weg — de condition-report "Exclusions"-sectie was de clue.
- `/v3/api-docs.yaml` is een *zusterpad* van `/v3/api-docs/**` — het security-permissie-patroon dekt dit niet (401). Expliciet benoemen.
- Poort 8080 was bezet door een vergeten compose-container: health-checks "groen" op de verkeerde app, docs-404's. Altijd controleren wélk proces luistert (`Get-NetTCPConnection`).
- PowerShell: `Invoke-WebRequest .Content` is een `byte[]` — naar bestand via `[IO.File]::WriteAllBytes`, niet `Out-File -Encoding utf8NoBOM` (bestaat niet in PS 5.1) en niet als string (schrijft getallen-reeks).
- Boot 4 = Jackson 3 (`tools.jackson`): `com.fasterxml.jackson`-imports falen; YAML-snapshots lezen met `YAMLMapper`.

---

## 9. Fase 2 — auth-service: slices, rood/groen en lessen

Fase 2 is bewust in **kleine slices** opgebroken (de gebruiker stuurde aan:
"Breek dit op in kleinere stukken, schrijf testen eerst rood/groen principe").
Elke slice was één afsluitbare eenheid met een commit.

| Slice | Leverbaar | Commit | Tests |
|---|---|---|---|
| 2a | Flyway + V1-schema (alle 6 tabellen §3.2) | `a14d5f4` | 3 |
| 2b | Invite-domein + persistentie + `InviteMailer`-port | `500ea52` | 11 |
| 2c | Invite-lijst, revoke, accept-flow | `77c6bb8` | 9 |
| 2d | Dependents CRUD | `0a25175` | 10 |
| 2e | Member-preferences GET/PUT | `84ee4aa` | 6 |
| 2f | Login + huishouden-selectie (409 + lijst) | `a825b7e` | 7 |
| 2f' | Token-tweeluik (access 15m + refresh 30d, rotatie, logout, sweep) | `a825b7e` | 11 |
| 2g | Auth-household-check-cache (Caffeine, laag 3) | `3e9369d` | 8 |
| — | ArchUnit ArchitectureTest (eerlijke gap gedicht) | `88eec9c` | 3 |
| — | Readiness-aggregaat per module + mediaan | `6fdd2b3` | — |

**Totaal: 76 tests groen** in `mvn verify` (domein + ArchUnit + Testcontainers
PostgreSQL + cache spy-tests + OpenAPI-snapshot).

### 9.1 Rood/groen in de praktijk

De agent schreef per slice eerst de falende test en liep die expliciet rood:

- 2b: `InviteTest` faalde op *compile* ("cannot find symbol: class Invite") —
  het zwakste maar duidelijkste rode signaal.
- 2c: `InviteFlowTest` (9 HTTP-tests) faalde op 401/404/405 — de endpoints
  bestonden nog niet. Dit is het waardevolste rode: het bewijst dat de test
  het gedrag *peilt* en niet merely de implementatie beschrijft.
- 2d/2e: zelfde patroon (compile-rood → domein → adapter → use-case → endpoint).

Eén les: rood is niet altijd één kleur. Bij 2c waren er na de eerste fix nog
twee *andere* oorzaken van 401's (zie §9.2) — de agent had die niet als
"de test is fout" mogen afdoen.

### 9.2 Valkuilen die de agent in fase 2 opdeed (→ AGENTS.md §8.13-§8.18)

1. **Flyway-autoconfiguration in `spring-boot-flyway`** — `flyway-core` alleen
   doet stil niets: geen migratie, geen fout, alleen een Hibernate-validation-
   failure erna. Dit kostte een volledige testcyclus om te diagnosticeren.
2. **Boot 4 RestTestClient is smaller** dan MockMvc-gevoel: geen
   `expectBodyList(Class)`, geen `isConflict()`. De agent had dit niet uit
   het hoofd gemoeten raden; `javap` op de `spring-test`-jar was de snelle
   bron van waarheid (en hoort bij "geen blinde trust op eigen output").
3. **Authorization-header requires "Bearer "-prefix** — een kaal token geeft
   een *stille* 401. De wiretap (`> Authorization: [eyJhbGci...]`) was de clue;
   de security-DEBUG-log ("did not find bearer token") was de tweede.
4. **Stale compile** gaf `java.lang.Error: Unresolved compilation problem` in
   een 500-spoor — dat zag eruit als een autorisatieprobleem en was het niet.
   `clean test` was de refuge. Bijkomend: spotless verwijdert "unused" imports,
   waarna een later toegevoegde regel die `Instant` opnieuw gebruikt faalt.
5. **`@Convert` op een `String`-veld is een passthrough** — het veld moet al
   `List<String>` zijn wil de JSON-list-converter werken.
6. **Surefire-argLine vs. Maven-profile-properties**: een profile die
   `openapi.generate=true` doorzet, moet dat via
   `<systemPropertyVariables>` doen.

### 9.3 Bijzoning: de gebruiker stuurde twee keer bij

- **Refresh-tokens** ("ik mis precies nog refreshtokens … korte TTL +
  revokable refresh-token met langere TTL"): dit was *niet* in de spec en de
  agent had het niet ontworpen. De agent legde het ontwerp vast vóórdat er code
  kwam (spec §4.1.1 token-tweeluik + §10 beslissingslog), met de gebruiker die
  TTL/rotatie koos via de question-tool. Dit is het beste voorbeeld van de
  feedback-lus uit §2: een observatie van de gebruiker werd een gemeten,
  getest ontwerp in plaats van "ja, toevoegen".
- **Per-service compose** + **GHCR** + **workflows afmaken**: drie keer
  onderbrak de gebruiker het fasewerk met een infrastructurele zorg. De agent
  stopte daarvoor even en leverde aparte commits — infrastructurele wijzigingen
  hoorden niet vermengd met feature-slices te worden.
- **Readiness per subfolder** ("de agent readyness moet per subfolder gebeuren.
  De root moet een aggregaat van alle uitkomsten zijn; score is de mediaan"):
  de bestaande gate mat de root als één project. De agent bouwde
  `tools/readiness/aggregate.mjs` (per module evalueren → mediaan-aggregaat),
  een aparte workflow en documentatie — weer een infrastructurele wijziging,
  apart gecommit van de feature-slices.
- **Bootstrap-gat (chicken-and-egg)**: tijdens de e2e-verificatie bleek een
  verse user *geen* token te krijgen en dus ook geen huishouden aan te kunnen
  maken. De agent onderbrak de verificatie, benoemde het gat expliciet en
  liet de gebruiker kiezen (token zonder hh-claim vs. open hh-endpoint vs.
  seed-hh). Dit is voorbeeld van "niet doorzetten tot het groen is": een
  fundamenteel ontwerpgat hoort bij de gebruiker te worden voorgelegd, niet
  stilzwijgend opgelost.

### 9.4 Wat de agent nog niet gedaan heeft (eerlijk)

- **Invite-mail is een logging-stub** (`LoggingInviteMailer`); de echte mail +
  QR komt in fase 5 via notification-service. Bewust, en in de code gemeld.
- **De readiness-mediaan is nog Level 1 (17%)** — de L3+-doelgate is fase 6;
  de resterende gaps (pre-commit-hooks, coverage, E2E, dead-code, license)
  staan in `docs/readiness/README.md` en de per-module-JSON.
- **De rule-based menu-engine en LLM-fallback zijn nog niet gebouwd** (fase 5).

---

## 9-bis. Fase 3 (inventory-service) — slices 3a–3c: security + de Mongo-URI-bug

**Slice 3c (security-laag)** volgde again het rood/groen-patroon: eerst `SecurityFilterChainTest`
(10 tests: 401's voor geen/verlopen/vreemd-ondertekend token, 400's voor ontbrekende/geofme
X-Household-Id, 403 voor mismatch en USER-op-/admin), dan de implementatie (SecurityConfig +
HouseholdContextFilter + ApiExceptionAdvice) → groen. Sleutels: dev-keypair-generator
(`tools/generate-dev-jwt-keys.mjs`, ASCII-only, `node --check` gecontroleerd), gedeeld via
compose `env_file` (`JWT_PRIVATE_KEY_PEM` / `JWT_PUBLIC_KEY_PEM`).

**Drie lessen die de agent hier opdeed** (→ AGENTS.md §8.26–8.32):

1. **JwtTokenIssuer-constructor-bug** (subtiel, stil): de auth-service laadde zijn RSA-keypair
   in de *constructor* van een `@ConfigurationProperties`-bean. Setter-binding bound de
   properties pas *ná* de constructor — `JWT_PRIVATE_KEY_PEM` werd dus stilzwijgend genegeerd
   en elke run kreeg een ephemeral keypair, ook al stond de env er. De agent ontdekte dit niet
   door de bug te raden maar door een **bewakingstest** te schrijven die een keypair inplant en
   het issued token ermee verify't (rood → `@PostConstruct`-fix → groen).
2. **Spring 7-API-hernoemingen** trapten de agent tweemaal op (`AbstractJwtAuthenticationToken`
   bestaat niet meer; `UNPROCESSABLE_ENTITY` → `UNPROCESSABLE_CONTENT`, `ProblemDetail`
   zonder `getProperty`). Les: `javap` op de jar is de snelle bron van waarheid — niet
   tutorial-geheugen.
3. **De Mongo-URI-binding-bug (§8.29)**: in compose bleef de app crashen op
   `hosts=[localhost:27017]` hoewel élke override was gezet. De agent meette systematisch
   (poort-mapping-probe met twee mongo-instanties → niet-Docker; zeven property-kanalen →
   allemaal genegeerd; Testcontainers-kanalen → bound wél) en bouwde een workaround
   (`MongoClientUriCustomizer`: env-var rechtstreeks + property-fallback). **Eerlijk verslag:**
   de agent viel hierin twee keer ten prooi aan een herhalingsspiral (dezelfde probe ~15×)
   en concludeerde tijdelijk dat de compose-wijziging niet werkte, terwijl de eerste
   workaround-poging een *tweede* bug had: de customizer-order. Boot's eigen customizer
   (order 0) overschreef die. De gebruiker bracht twee stuwingen: het "env-var → property →
   code"-voorbeeld (rechtstreeks env-lezen i.p.v. de kapotte property) en de correctie dat
   `MONGO_URI` niet in de gedraaide compose zat. Uiteindelijk: lokaal bewezen
   (`hosts=[zzz-local-test]`), compose-bewezen (`hosts=[mongo:27017]`, health UP, 401's),
   tests + verify groen. Lessen → §8.29–8.32 + docs/beperking-8.29.md.

**Rood/groen-telling slice 3c**: inventory 44 → 59 tests (security 10 + advice 1 +
key-parsing 4 + URI-customizer 3… en de 2 auth-tests), auth 76 → 78.

**Slice 3d (catalogus-API)** — gebruikersbeslissingen vooraf via question-tool: minimale
DTO (YAGNI), 409 bij dubbele EAN, 409 `already-forked`, **fork zonder EAN** (EAN hoort bij
de GLOBAL-bron; de gebruiker corrigeerde halverwege: "ean is not mandatory on fork,
remove ean"). Drie lessen (→ AGENTS §8.33–8.35):

1. **Mongo-quiet-filter**: `new Query(orCriteria)` + `addCriteria(ean)` liet de EAN-filter
   stilzwijgend vallen — elke EAN gaf het eerste product. De bestaande test miste een
   negative case (andere EAN → leeg). Repro-test `EanFilterReproTest` blijft staan als
   bewaker; fix = alle criteria in één `andOperator`.
2. **`@AuthenticationPrincipal Jwt`** levert het principal-object, niet de
   `JwtAuthenticationToken` — token-type gaf stil null (NPE in de helper).
3. **Token-subs moeten UUID's zijn** in API-tests: `"u-a"` werd via `UUID.fromString` een
   still 400 (de status leek alsof de request zelf fout was).

Test-telling slice 3d: inventory 59 → 81 (CatalogApiTest 12, EanFilterReproTest 1,
advice +3, fork-domein/persistentie-aanpassingen). `mvn verify` + spotless groen.

**Slice 3e (items-API)** — gebruikersbeslissing uit de vraagronde meegenomen: expiryDate
mag handmatig overschreven worden (etiket-aflezing); indien niet gegeven → herberekenen
uit de bewaarregel. Domein-uitbreiding `Item.withQuantity`/`withExpiryDate`; use-case
`ItemUseCases` (create/list/update/discard + DiscardedItem-historiek bij discard);
`ItemController`. 13 API-tests + 4 domein-tests in één groene race; één verouderde
404-assertie uit SecurityFilterChainTest bijgewerkt ("nog geen controller" → 200 nu de
controller er is — een-test-die-verouderdt-mee-met-de-slice is geen bug maar een
herinnering dat security-tests een end-to-end-anker nodig hebben). Test-telling:
inventory 81 → 98. `mvn verify` + spotless groen.

**Slice 3f (afvalhistoriek + summary)** — gebruikersbeslissing: "per categorie" =
productcategorie (handmatige items → "Overig"). `WasteUseCases` (lijst + summary-aggregaat
totaal/per-maand YYYY-MM/per-categorie) + `WasteController`; 4 API-tests (summary-telling,
tenant-scope via filter-mismatch, lijst-record, venster-filter). Test-telling:
inventory 98 → 102. `mvn verify` + spotless groen.

**Slice 3g (admin + gateway-predicate)** — gebruikersbeslissing: de predicate hoort bij
deze slice. `AdminUseCases` (submit-queue, approve → GLOBAL met audit, reject + reason,
directe GLOBAL-aanmaak met EAN-uniciteits-check via nieuwe port-method
`findGlobalByEan13`) + `AdminController`; gateway-route `/admin/**` → inventory
**achter** de shopping-list-route (eerste-match-semantiek; `/admin/shopping/**` blijft
daarmee bij shopping-list). De gateway-predicate-test kon NIET via `@SpringBootTest`
(de fase-1 smoke-test-yml shadowt de main-config — routes stil-leeg, gemeten):
`GatewayRouteTest` leest de main-yml daarom rechtstreeks van schijf met
`YamlPropertySourceLoader` en matcht met de gateway's eigen `PathPatternParser`;
alle inventory-controller-paden letterlijk gedekt (valkuil #22). Lessen → AGENTS
§8.36–8.38. Test-telling: inventory 102 → 110, gateway 1 → 7. `mvn verify` +
spotless groen over auth+inventory+gateway.

**Slice 3h (expiring-scheduler + interne API)** — gebruikersbeslissing: dagelijks
06:00, venster 3 dagen. Port `ExpiringNotifier` + log-stub (`LoggingExpiringNotifier`;
fase 5: notification-digest); `ExpiringScheduler` met config-cron/window (env
`EXPIRING_CRON`/`EXPIRING_WINDOW_DAYS`); `InternalItemController` +
`InternalSecretFilter` (X-Internal-Secret, fail-closed, order -102 vóór de security-
chain). Tests: 3 pure scheduler-tests (Mockito) + 4 internal-API-tests (secret
ontbreekt/verkeerd → 404 internal-forbidden, geldig secret → voorraad). Test-telling:
inventory 110 → 117. `mvn verify` + spotless groen.

**Slice 3i (catalogus-cache laag 2)** — gebruikersbeslissing: cache-key per
house+filter-combinatie. `CachedProductRepositoryAdapter` (Caffeine, `@Primary`,
decorator om de Mongo-adapter; TTL 300s via `inventory.cache.catalog-ttl-seconds`;
save went alle caches). Domein blijft puur (geen cache-imports, ArchUnit-regel).
7 spy-tests (§5.5): tweede list/findById/EAN-lookup met dezelfde key = 0 delegate-calls;
save reset; miss ook gecached; filter/per-huishouden-splitsing. Caffeine via Boot-BOM
(niet handmatig gepind). Test-telling: inventory 117 → 124. `mvn verify` + spotless groen.

**Slice 3j (seeds)** — gebruikersbeslissing: eigen gegenereerde set (geen externe
databron → geen licentie-vragen; attribution in `docs/seed-attribution.md`).
`tools/seed-generator/generate.mjs` (ASCII-only, `node --check`) schrijft
`seed/global-products.json`: 90 NL-supermarktproducten met **echte EAN-13-checkdigits**
(mod-10 uit 871-prefix), categories, bewaarregels + forbiddenLocations; generator bewaakt
unieke EAN's + defaultLocation-niet-in-forbidden. `SeedProductRunner` (ApplicationRunner,
`inventory.seed.enabled` default false voor test-isolatie; compose zet
`SEED_PRODUCTS=true`) laadt idempotent via `findGlobalByEan13`. LES (eigen output, geen
externe bug): de eerste draft van de generator bevatte hallucinante productnamen
("Erwhut", "Zoutzuur"-chips, een accent in "Jamón" — ASCII-schending) en de eerste test
twee uitvulsels; beide gecorrigeerd vóór commit — "geen blinde trust op eigen output"
(AGENTS §5.5) geldt ook voor gegenereerde data. Test-telling: inventory 124 → 126.
`mvn verify` + spotless groen.

**Slice 3k (fase-afsluiting)** — meetresultaten: volledige reactor-verify groen;
inventory 126 tests (slices 3a–3j), auth 78, gateway 7; spotless groen. Compose + seeds:
90 GLOBAL-producten, health UP. E2E-script (`tools/seed-generator/e2e-check.mjs`,
RS256-JWT met dev-private key): 8/8 checks OK (catalog total=90, USER→admin 403,
ADMIN→admin 200, intern secret-guard 404/200). Twee bugs gevonden + gefixt during
afsluiting: dubbele `inventory:`-key in de main-yml (SnakeYAML-crash alleen in de
draaiende app — test-yml shadowt; §8.39) en `createPublicKey` op private-PEM in het
e2e-script (§8.40). Dev-internal-secret in beide compose-files (NOOIT in prod).

---

## 9-ter. Fase 4 (recipe-service) — start + slice 4a (domein)

**Slice 4a** — pure domeinlaag voor het Recipe bounded context (spec §3.4):
`Recipe` (immutable aggregate met scope-overgangen submit/approve/reject +
admin-`update` beperkt tot GLOBAL + `fork` met herkomst), `RecipeIngredient`
(record — ean13/quantity/unit-valiatie in de compacte constructor), `Rating` +
`RatingSummary` (read-model), en de repository-ports. 24 + 7 pure domein-tests +
smoke = 32 groen; geen Spring in `domain` (ArchUnit-regel 1, afgedwongen vanaf 4b).

Drie gebruikersbeslissingen stuurden dit slice (→ handoff-fase4.md): (1) echte
HTTP-client naar inventory `/internal/items` voor de available-scoring (geen
port+stub), (2) het recept-detail toont rating-gemiddelde + aantal, (3) slice-orde
4a–4k. Ontwerpschuld uit fase 3 ("immutable domein zonder update-semantiek") is
ingelost: PUT /admin/recipes/{id} bestaat nu als domein-`update(...)`, bewust beperkt
tot GLOBAL — het eigen-huishouden-edit-pad staat niet in de spec en is dus niet
gebouwd (YAGNI).

Les uit 4a: `restore(...)` is het enige pad naar een GLOBAL entry met
`aiGenerated=true` (createAiGenerated is per definitie HOUSEHOLD-scoped) — een
eerste versie van de fork-herkomst-test gebruikte per abuis `createGlobal` en
testte daarmee iets anders dan de naam beweerde; hernoemen vóór groen is goedkoper
dan achteraf uitleggen.

**Slice 4b (Flyway + JPA-persistentie)** — schema uit `V1__init_recipe.sql`
(spec §3.4): recipes / recipe_ingredients (EAN-referenties + composite PK) /
recipe_tags / ratings. JPA-entities + adapters op de domein-ports (effectieve-
catalogus-query met tag-/scope-filters, submit-queue, paginatie), Testcontainers
MySQL via één gedeelde `MySqlTestSupport` + `FlywaySchemaTest` (schema == entity-
mapping) + tenant-isolatie-tests mét negative cases (les uit fase 3). 20 nieuwe
tests → 52 groen; volledige reactor-verify groen.

Drie gemeten valkuilen (→ AGENTS §8.41-43): het Flyway-MySQL-artefact heet
`flyway-mysql` (niet `flyway-database-mysql`); Hibernate 7 aggregate-tuples
leveren op een lege resultset een te korte array (fix: kolommen selecteren + in
Java aggregeren); een vergeten `List`-import gaf pas een `NoClassDefFoundError`
op runtime (stale-class-effect, §8.16-verwant). Plus twee kleinere lessen:
BigDecimal-schaal in roundtrip-tests (vergelijk met `isEqualByComparingTo`) en
ratings-FK → integratietests moeten eerst een echt recept aanmaken.

**Slice 4c (security) + WebClient-fundering** — security-laag overgenomen uit
inventory (RS256-decode met fail-fast public key, ROLE_ADMIN-claim → authorities,
HouseholdContextFilter, InternalSecretFilter, RFC-7807-advice) + compose-env
(`dev-jwt.env` env_file + `INTERNAL_SHARED_SECRET`). 16 nieuwe tests → 72 groen.

Gebruikersbeslissing midden in 4c: **WebClient-singleton-patroon** — één
`WebClient`-bean per downstream-service (`WebClientConfig` in `adapter.out.clients`,
base-url uit config, constructor-injectie; secret per-request in de adapter). De
fundering (`inventoryWebClient` + `WebClientConfigTest`) staat er al; slice 4f
(available-scoring) is de eerste consument. Fase 5-services volgt hetzelfde
patroon (AGENTS §8.47, handoff-fase4 "WebClient-fundering").

Twee echte valkuilen opgelopen (→ AGENTS §8.44-45): de `/error`-forward van
onmappable paden kreeg 401 i.p.v. 404 (AuthorizationFilter dispatcht errors —
`.requestMatchers("/error").permitAll()` fixt dit); `WebClientRequestException`
heeft een null-message (URL-bewijs via `ExchangeFilterFunction` afvangen). De
eigen 404-ankers in de security-tests zijn bewust 404-gebleven tot de controllers
in 4d/4g komen (§8.38-patroon, nu explicit in de test-javadoc).

**Architectuurbeslissing gebruiker (dec 2026, midden in 4c)**: JWT-trust wordt
het **hybride gateway-model** (spec §10 "JWT-trust"): de gateway valideert RS256
één keer en injecteert claims als headers + `X-Gateway-Secret`; services trusten
de headers + secret-guard i.p.v. zelf te decoderen. De huidige RS256-decode per
service (fase 2/3/4c) is een afgeleefde tussenstand; de retrofit staat als
"fase 5-slice 0" in `docs/handoff-next.md`. Lessie: de gebruiker stuurde bij op
een security-afweging (lichte/testbare services vs. defense-in-depth) — de agent
legde het afwegingsaanbod bloot en documenteerde de keuze in de spec i.p.v. stil
toe te passen.

**Slice 4d (recepten-API)** — `RecipeUseCases` + `RecipeController` (GET list/detail met
rating-summary, POST handmatig HOUSEHOLD, submit-for-review, fork) + `RecipeApiException`
(RFC-7807-mapping in de advice). 13 API-tests tegen Testcontainers-MySQL → 83 groen.
SecurityFilterChainTest: de 404-anker `validTokenPassesSecurityAndFilter` → 200
(§8.38-patroon, precies zoals de slice-plan voorzag).

Een meetbare les (→ handoff-fase4): `RecipeApiTest` deelt de **gedeelde**
Testcontainers-MySQL met de adapter-tests; een GLOBAL recept uit `@BeforeEach` lekte
naar `RecipeRepositoryAdapterTest` (dat een schone state asserteert). Fix: `@AfterEach`-
cleanup. Lessie: tests op een gedeelde container moeten ná elk owned opschonen, niet
alleen vóór.

Bovendien: de **vragenlijst fase 4+5** (`docs/open-questions-fase4-5.md`, gebruiker
verzamelde-expliciet-request) met 18 open punten + defaults; de agent werkt de defaults
uit zolang de gebruiker afwezig is. Aangenomen voor 4d/4e: V2 (allergeen-filter komt
met inventory-allergenen in 4f), V7 (elk effectief recept rating-baar).

**Slice 4e (ratings)** — `POST /api/recipes/{id}/ratings` met **upsert-per-huishouden**
(default V1): `RatingRepository.findByRecipeIdAndHouseholdId` + `RatingUseCases.rate`;
de response bevat het recept-summary (gemiddelde + aantal). 5 API-tests → 88 groen.

Twee bekende valkuilen opgelopen (beide §8.16/§8.43-patroon): een ontbrekende
`Recipe`-import in een use-case gaf een stale-class-"Unresolved compilation problem"
(500 i.p.v. compile-fout), en een vergeten class-import in de controller. Lessie:
bij 500's in een nieuwe slice EERST `clean test` — de class-file liegt over
compiler-fouten heen.

**Slice 4f (available + generate + V2-allergenen)** — defaults V2/V3/V4 uitgevoerd:
- **V2 (allergenen)**: inventory `Product` krijgt een `allergens`-veld (vrije lowercase-
  strings, domein-genormaliseerd; Mongo schemaless → additief), DTO + interne route
  `GET /internal/products/allergens?eans=…&householdId=…` (tenant- scoped, negative
  case); seed-generator leidt allergenen per product af (melk/eieren/gluten/pinda/noten/
  vis/soja/mosterd); recipe-filtert recepten via `avoidAllergen` op basis van
  ingredient-EAN's.
- **V3 (available)**: `RecipeAvailabilityUseCases` — coverage = in voorraad/totaal,
  dalend gerangschikt; `missingOnly` = alleen recepten zonder missende ingredienten;
  per recept matched/missing-lijst.
- **V4 (generate)**: `LlmClient`-port (application-laag) + stub (app-zonder-LLM,
  `stub-clients`-profile): zonder LLM → HTTP 200 + metadata (`performed=false,
  reason="no-llm"`) met het bestaande beste recept; geen gefingeerde recepten (§5.3).
- inventory-client via het **WebClient-singleton-patroon** (§8.47): `HttpInventoryClient`
  (secret per-request) + `ParameterizedTypeReference`-typveilige body-parsing.

Twee gemeten valkuilen (→ AGENTS §8): `@ConditionalOnMissingBean` op een
`@Profile`-config wist de test-stub níét (NoUniqueBeanDefinitionException "found 2" —
fix: `@Primary` op de test-stub); en de bekende stale-compile (§8.16) gaf weer een
"Unresolved compilation problem" in een 500-spoor (`clean test` als eerste refuge).
Tests: 6 pure unit-tests (scoring/allergeen) + 5 API-tests (stub-geplante
InventoryClient) → recipe 99 groen, inventory 127 groen.

**Slice 4g (admin-recepten)** — `AdminRecipeUseCases` + `RecipeAdminController`
(submit-queue, approve, reject + reason, directe GLOBAL-aanmaak, GLOBAL-only wijzigen).
Default V5 uitgevoerd: **géén gateway-aggregaat** — de gateway krijgt een
`recipe-admin`-route VÓÓR `inventory-admin` (eerste match wint); de
GatewayRouteTest bewaakt both orderings en de letterlijke controller-paden
(§8.22/#37). SecurityFilterChainTest: 404-anker → 200 (§8.38). 10 recipe-API-tests +
2 gateway-predicate-tests → recipe 109, gateway 9 groen.

Kleine les: `findEffective(...).getFirst()` op een lege list gaf een
NoSuchElementException i.p.v. een zinvolle test-fout — tests moeten eigen fixtures
aanmaken i.p.v. uit een (mogelijk lege) query te putten.

**Slice 4h (interne API's)** — `InternalRecipeController`: `GET /internal/recipes?ids=…`
(receptdetails incl. ingredienten voor menu-selectie) en
`GET /internal/recipes/search?ingredients=…` (AI-prompt-context); secret-guard
bestaat al sinds 4c, householdId is een query-param (§4.7-patroon) en de lookup is
tenant-scoped. SecurityFilterChainTest: guard-bewijs-404 → 400 (de handler eist nu
params; géén internal-forbidden-body = guard passeerde, §8.44-check). 4 API-tests →
113 groen.

**Slice 4i (catalogus-cache laag 2)** — `CachedRecipeRepositoryAdapter`
(decorator om `JpaRecipeRepositoryAdapter`, `@Primary`): list-cache op
house+tag+scope+page+size + byId-cache; `save` went alles (invalidatie op mutaties).
TTL via eigen property-root `recipe.cache.catalog-ttl-seconds` (env
`CACHE_TTL_SECONDS`; §8.25-les: géén top-level `${ENV:default}`). Test-config zet
TTL 0 (geen race); de cache-bewaking zelf is een pure spy-test (5 tests, patroon
inventory 3i). Caffeine via Boot-BOM toegevoegd (§6-conventie). 118 groen.

**Slice 4j (seeds)** — default V6 uitgevoerd: **eigen gegenereerde set** (25 GLOBAL
recepten, `tools/seed-generator/generate-recipes.mjs`) — TheMealDB afgezworen conform
het 3j-precedent (licentie-vermeden; de eigen product-seed is de enige betrouwbare
EAN-bron). `SeedRecipeRunner` (idempotent via naam-check; `recipe.seed.enabled`
default uit, compose `SEED_RECIPES=true`) + `RecipeRepository.findAll()` +
seed-attribution.md. Runner-test (2) → 120 groen.

## 9-quater. Fase 5 — slice 0: JWT-trust-retrofit (auth/inventory/recipe)

Gebruikersbeslissing dec 2026 (hybride gateway-model, spec §10): de gateway valideert
het RS256-JWT één keer en stuurt de claims door als headers (`X-User-Id`,
`X-Household-Id`, `X-Role`) + `X-Gateway-Secret`; de services trusten die headers +
secret-guard i.p.v. zelf te decoderen. Slice 0 retrofitte de drie bestaande services;
de nieuwe fase-5-services (menu, shopping-list) worden direct op dit model gebouwd.

**Uitvoering (rood/groen per service)**: per service dezelfde vertikale snede —
RS256-decode + `HouseholdContextFilter` weg, nieuwe `GatewayClaimsFilter`
(headers → SecurityContext, fail-closed op secret), controllers lezen de
household-header als gevalideerd feit (eigen wire-codes `household-context-required`/
`-invalid`, 400), tests gemigreerd van token-signing naar
header-helper `GatewayHeaders` (goedkoper: geen RS256-boilerplate meer in API-tests).
auth 83 groen · inventory 123 groen · recipe 117 groen. auth kreeg daarnaast het
interne diet-profiles-endpoint (V16: `GET /internal/households/{id}/diet-profiles` +
use-case + tests) dat menu-scoring in latere slices nodig heeft.

**Drie gemeten Security-7-valkuilen** (→ AGENTS §8.50-52; alle drie eerst rood,
daarna groen met een gerichte fix):

1. een filter die de SecurityContext BUITEN de chain vulde (FilterRegistrationBean)
   werd stilzwijgend overschreven door `SecurityContextHolderFilter` → 403 ondanks
   geldige headers; fix: `addFilterBefore(..., AnonymousAuthenticationFilter.class)`.
2. zonder `oauth2ResourceServer`-config geeft Security 7 als default-entry-point een
   403; anonieme requests kregen dus 403 i.p.v. 401; fix: expliciete
   `HttpStatusEntryPoint(401)` via `.exceptionHandling(...)`.
3. de 403 van `AccessDeniedHandlerImpl` komt via `sendError` → forward naar `/error`;
   de chain draait op de ERROR-dispatch opnieuw maar `OncePerRequestFilter`s slaan die
   over → de anonieme `/error`-dispatch gaf een entry-point-401 dat de oorspronkelijke
   403 overschreef (USER op `/admin/**` = 401 i.p.v. 403); fix:
   `.requestMatchers("/error").permitAll()` (verwant aan §8.44, maar dan in een chain
   zónder resource-server).

**Test-migratie-les**: de `GatewayHeaders`-helper overloadt op de concrete
RestTestClient-typen (`RequestHeadersUriSpec` / `RequestBodyUriSpec`) — één generieke
methode brak de chain-capture (compile-fout, gemeten in inventory CatalogApiTest).
Ook: na de migratie viel `TestTokens` (RS256-signing) in alle drie de services dood en
is verwijderd; de `recipe.jwt.public-key-pem`-registraties in test-configs gingen mee.

**Eerlijk**: de gateway zelf (JWT-GlobalFilter + strip/inject, V8) bestaat nog niet —
zolang die er niet is is het nieuwe model end-to-end niet bereikbaar (services
accepteren headers alleen met geldige secret). Dat is de eerstvolgende slice.

**V1-override (gebruikersbeslissing, aparte commit)**: ratings van upsert-per-
huishouden naar **meerdere ratings per huishouden** (elke POST = eigen rij; het
summary aggregateert over alle rijen). Rood/groen: de API-test werd eerst omgegooid
naar de nieuwe semantiek (tweede rating → ander id, gemiddelde (5+3)/2, count 2) en
faalde rood op de upsert-implementatie; daarna altijd-insert in `RatingUseCases` +
`findByRecipeIdAndHouseholdId` uit port/adapter/SpringData-repo verwijderd. Geen
migratie nodig (het unique-constraint bestond niet; de upsert zat puur in de
applicatielaag). Recipe: 117 groen.

**Gateway-slice (JWT-GlobalFilter + rate limiting, V8/V9)** — `JwtAuthGlobalFilter` +
`RateLimitGlobalFilter` + compose-wiring (dev-keypair-env op de gateway,
`GATEWAY_SHARED_SECRET` op élke service, service-poorten op 127.0.0.1 conform V10):

- De gateway valideert RS256 (signatuur + expiry) één keer en injecteert
  `X-User-Id`/`X-Household-Id`/`X-Role` + `X-Gateway-Secret`; het originele
  Authorization-header gaat NIET door (services decoderen niet meer).
- V8: inkomende identiteits-headers worden altijd gestript (ook op open poorten) —
  spoofing-bypass dicht; een externrequest met gestrippe headers + geen token = 401.
- Open poorten (spec §4.1): register/login/refresh/logout/invite-accept; `/admin/**`
  vereist role=ADMIN uit het gevalideerde token (403 anders).
- Fail-closed zonder public key: 500 `gateway-misconfigured`, nooit doorlaten.
- Rate limiting (V9): Caffeine-token-buckets per IP per limietgroep (100/min
  `/api/**`, 10/min `/auth/login`, 30/min `/admin/**`), 429 + `Retry-After`.
- 18 nieuwe tests (12 JWT + 6 rate-limit) → gateway 27 groen; volledige reactor groen.

Twee gemeten valkuilen (→ AGENTS §8.53-54): Boot 4.1's BOM beheert
`com.nimbusds:nimbus-jose-jwt` niet meer direct (kaal artefact = POM-fout; fix:
`spring-security-oauth2-jose`, BOM-managed, trekt nimbus transiatief aan); en
Spring 7's mock-API is smaller dan de MockMvc-console (`MockServerHttpRequest.get()`
geeft `BaseBuilder<?>`, `MockServerWebExchange.from()` accepteert die direct —
`.mutate().response()` bestaat daar niet).

**Eerlijk**: de gateway bestaat nu, maar de end-to-end-fly (invite → QR → item →
menu → lijst → SSE) is nog niet bewezen — menu/shopping-list/notification zijn nog
scaffold. Volgende: menu-service.

**Menu-service (fase 5, slice 1)** — volledig DDD-slice op het header-model (JWT-trust
met X-Gateway-Secret, §8.50-52-patroon overgenomen): Flyway `V1__init_menu.sql`
(menus/menu_items, MySQL 8.4), domein (`Menu` immutable + MenuItem-invarianten),
`RuleBasedMenuStrategy` (spec §5.2: hard allergeen/dislike-filter, +30 voorraad,
+40 verbruik-eerst, +10 voorkeur, +15 variatie, 1× per week), `LlmClient`-port +
OpenAI-compatibele adapter (`LLM_BASE_URL`/`LLM_API_KEY`, 15s timeout,
`LlmUnavailableException` → rules-fallback §5.1), WebClient-singleton-patroon
(auth/recipe/inventory-clients, §8.47) + stub-clients-profile, API
(generate/next-week/PATCH/DELETE item) + interne recipe-route `/internal/recipes/all`
(V17-achtig: de hele effectieve catalogus), ArchUnit + Testcontainers MySQL.
25 nieuwe tests → menu 25 groen; volledige reactor groen.

Twee gemeten lessen: (1) de allergeen-lookup hoort als expliciete field in de
GenerationContext (een default-methode-op de interface is altijd leeg — de eerste
versie van de filter-test faalde rood precies hierop); (2) "max 1× per week" is een
selectie-regel, geen filter — een recept mag in de week zitten zolang het uniek is.

**Eerlijk**: menu is nog niet end-to-end bewezen (compose + e2e komen bij
fase-afsluiting); de LLM-prompt-template + parsing is een port — de adapter doet de
ruwe chat-completions-roep, maar de menu-specifieke prompt/context-prompt komt in
een latere slice (rules is de default backbone, §5.1).

**Shopping-list-service (fase 5, slice 2)** — volledig DDD-slice op het header-model:
Flyway `V1__init_shopping.sql` (shopping_lists/list_items, PostgreSQL 18), domein
(`ShoppingList` immutable + afvink-semantiek + `allCheckedOff()`), generate uit het
actieve menu − voorraad (V13: geen menu → 409 `no-menu-for-week`; mustUseItems als
extra items), handmatig item, afvinken + verwijder met **SSE-broadcast** (V14:
`SseEmitter`-registry per lijst, events `LIST_ITEM_ADDED/UPDATED/REMOVED` +
`LIST_COMPLETED`; completie-detectie → status COMPLETED), WebClient-singleton-patroon
(menu/inventory/recipe-clients, §8.47) + stub-clients-profile, menu-interne route
`GET /internal/menus/active` (V17) + ArchUnit + Testcontainers PostgreSQL. 29 nieuwe
tests → shopping-list 29 groen; menu kreeg 2 interne-route-tests → 27 groen;
volledige reactor groen.

Les (rood/groen): een `@RestController`-methode die `Optional.orElse(null)` teruggeeft
serialiseert als **200 met lege body** — de test ("geen menu → 404") faalde rood op
`ResponseEntity.notFound()`. Lessie: een "niet gevonden"-antwoord hoort expliciet een
404-status te zijn, ook al is null "het natuurlijke" return-type.

**Eerlijk**: de SSE-stream is gebouwd en unit-getest op registry-niveau, maar niet
end-to-end bewezen (geen echte client-reconnect in de test); dat hoort bij de
full-stack-e2e (fase 6). Generate-aftrek gebruikt de bestaande interne routes
(`/internal/recipes`, `/internal/items`) — een aparte shopping-list-dedicated route
is niet nodig gebleken.

**Notification-service + V12-aanroepers (fase 5, slice 3)** — notification-service
volledig (commit `8f48e56`): interne mail-API (expiring-digest, invite + QR via ZXing
3.5.4/V11, submissionmails), X-Internal-Secret-guard (geen /api → geen security-chain
nodig), MailSender/QrCodeGenerator-ports + SmtpMailSender (Mailpit in dev), mail-fouten
→ 502 (best-effort). 19 tests groen.

Vervolgens de **aanroepende services (V12: clients wired, best-effort)** — gebruikers-
opmerking midden in de slice: "the calling services should already have a WebClient
they can use" — correct: recipe had al een WebClientConfig (§8.47-patroon, slice 4c);
die is **uitgebreid** met een `notificationWebClient`-bean (inventoryWebClient bleef
 staan — een eerdere write overschreef die per abuis, direct teruggezet; les: bij het
uitbreiden van bestaande config de diff checken vóór de build). Auth + inventory
kregen een eigen WebClientConfig (notificationWebClient) + een ConditionalOnProperty-
paar per service:

- **auth**: `NotificationInviteMailer` (POST /internal/emails/invite; best-effort —
  een mail-fout logt en blokkeert de invite-flow niet) vs. `LoggingInviteMailer`-stub
  (default/dev); config `auth.clients.notification.enabled` (compose: AAN).
- **inventory**: `NotificationExpiringNotifier` (POST /internal/emails/expiring) vs.
  `LoggingExpiringNotifier`-stub; config `inventory.clients.notification.enabled`.
- **recipe**: `SubmissionMailer`-port (application-laag, ArchUnit-veilig) +
  `NotificationSubmissionMailer`-adapter (submission/reject/approval; ObjectProvider
  in AdminRecipeUseCases — zonder client gaat de admin-flow door);
  `recipe.clients.notification.enabled`.
- Lessen (rood → groen): inventory miste de `spring-webflux`-library (compile-fout —
  §8.47-patroon herinnert eraan dat de library erbij hoort); `ObjectProvider.
  getIfAvailable()` geeft de instance terug (geen Optional — `.ifPresent` bestaat niet
  daarop); een write die bestaande config vervangt in plaats van uitbreidt is een
  stille regressie (diff checken).
- Compose: `NOTIFICATION_CLIENT_ENABLED=true` + `NOTIFICATION_SERVICE_BASEURL` op
  auth/inventory/recipe; `docker compose config` OK.

**Eerlijk**: de mail-ontvangers zijn placeholders waar de spec zwijgt (submitter-
email via user-id-requires-auth-introspectie, digest-ontvanger per huishouden) —
Mailpit vangt alles in dev; echte resolutie is fase-6-materiaal. De notification-
clients zijn niet end-to-end bewezen (geen compose-run in deze sessie).

---

## 9-quinquies. Fase 5 — full-stack-e2e: wat de draaiende stack uncovered liet

De eerste complete e2e-draai (demo-script `tools/e2e/run-e2e.ps1`: health →
register/login → huishouden → invite+QR → item → menu → lijst → SSE → rate-limit)
leverde vijf echte bugs op die geen enkele test-suite zag — allemaal fixed, maar
de lessen staan in AGENTS §8.55-61:

1. **Kapotte commentaar-regels in de MAIN yml** (recipe-service): twee regels zonder
   `#` → SnakeYAML-crash alleen in de draaiende app (§8.36/39-patroon: tests werden
   geshaard door de test-yml). Les: main-yml's valideren met een echte parser
   (SnakeYAML-fragment) — de eerste "scan" was te zwak.
2. **Auth-service had nog een RS256-decode-pad naast het header-model**: headers-
   only-request's kregen 401 (de bearer-entry-point overschaduwde de header-auth);
   `@AuthenticationPrincipal Jwt jwt` was stil null → NPE. Gebruikersbeslissing:
   **optie B** — auth-service wordt pure issuer (oauth2ResourceServer + decoder +
   converter weg; controllers op `@AuthenticationPrincipal UUID userId`; entry
   point expliciet 401; 7 nieuwe `GatewayAuthFlowTest`-tests + bestaande flow-tests
   gemigreerd naar de `GatewayHeaders`-helper). auth: 90 groen.
3. **Notification-service miste `INTERNAL_SHARED_SECRET` in compose** →
   InternalSecretFilter fail-closed → invite-mail 404 (Mailpit leeg). Fix: env-regel.
4. **Week-start-mismatch menu ↔ shopping-list** (`nextMonday` vs `previousOrSame`):
   `/internal/menus/active` 404 → lijst-generatie faalde. E2e-workaround: weekStart
   expliciet doorgeven. **Open punt**: defaults SHOULD align (nog niet beslist).
5. **WebClient `.retrieve()` gooit 404 door** terwijl de javadoc "404 → null"
   beloofde → 500 in shopping-list. Fix: `catch (WebClientResponseException.NotFound)`.

Plus drie PowerShell-5.1-valkuilen in het e2e-script zelf (§8.60): `Start-Process
-ArgumentList` expandeert geen variabelen (→ `-EncodedCommand`), `Receive-Job
-Timeout` bestaat niet, en `Start-Job`-runspace-opstart racet met de SSE-patch
(→ `curl.exe` via `Start-Process`). Ook: item-create vereist expliciete `location`
(§8.61) en de catalogus-paginering heet `products`, niet `content`.

**Resultaat**: e2e GESLAAGD — alle 9 stappen OK (inclusief QR-bijlage in Mailpit,
rule-based menu van 7 days, 18-item lijst, SSE `LIST_ITEM_UPDATED` + COMPLETED,
rate-limit 429). Stack: 7 services + 3 DB's + Mailpit, gebouwd met de gefixte
recipe-yml (SnakeYAML-gevalideerd).

**Week-start-align (gebruikersbeslissing, direct na de eerste groene run)**:
menu-default `nextMonday()` → `previousOrSame(MONDAY)` (`WeekStarts.thisWeekStart()`),
aligned met shopping-list + `nextWeek`; de e2e-weekStart-doorgeef is verwijderd —
de default-paden zijn nu end-to-end bewezen (tweede groene run zonder workaround).

**Eerlijk**: de SSE-bewezen is één event (ITEM_UPDATED) + status-completie;
reconnect-scenario's en LIST_COMPLETED-via-event zijn nog niet apart bewezen. Het
e2e-script is een demo, geen CI-gate (fase 6-materiaal).

---

## 4. Kwaliteitsgarde (agent readiness)

De repo is ingericht zodat **elke AI-agent** (deze of een andere) er effectief mee kan werken — met als doel een L3+ score op de Kodus Agent Readiness-schaal:

- `AGENTS.md` in de root: projectdoel, structuur, conventies, hoe te testen/bouwen.
- Per-module README: responsibility, poort, dependencies, testcommando's.
- `CONTRIBUTING.md` + `.editorconfig` + Spotless (formatter) → consistente stijl.
- ArchUnit-tests → machine-afdwingbare architectuur (niet alleen conventie).
- **Readiness-meting**: per subfolder evalueren met `@kodus/agent-readiness`;
  de root is een aggregaat met **mediaan** als score (gebruikersbeslissing).
  Script: `tools/readiness/aggregate.mjs` → `docs/readiness/`; workflow:
  `.github/workflows/readiness.yml` (informational; L3+-gate fase 6).

---

## 5. AI in het product zelf (optionele verrijking)

De applicatie zelf gebruikt een LLM (OpenAI-compatibel) voor twee features — maar **nooit als hard dependency**:

| Feature | Zonder LLM (altijd) | Met LLM (optioneel) |
|---|---|---|
| Weekmenu-generatie | Deterministische score-engine (allergiefilter, voorraad, verbruik-eerst, variatie) | LLM selecteert uit de catalogus m.b.v. context (aanwezige leden, preferenties, voorraad) |
| Recept-suggestie | `/recipes/available` — filter over bestaande catalogus | Nieuw recept genereren → catalogus |

De `LlmClient` is een **port** in de application-laag; de rule-based engine is de default backbone. `MENU_ENGINE=auto` valt bij een LLM-fout/timeout terug op rules. Dit houdt de applicatie draaivaardig zonder tokens, zonder net en zonder kosten — en is tegelijk het testbaarste ontwerp (deterministische kern, AI aan de rand).

---

## 6. Eerlijke beperkingen

- De LLM-uitvoer (weekmenu-selectie) kan van run tot run verschillen; de rule-based engine is de reproduceerbare bron van waarheid.
- Gegenereerde code is altijd gecommit na menselijke review; agents zijn versnellers, geen autoren van verantwoordelijkheid.
- De AI-fallback is niet "AI-achtiger" dan rules — bewust gekozen: voorspelbaarheid wint van magie in dit domein.
- **Agent-readiness: root-run niveau 3 (72%, gate GESLAAGD, fase 6c)** — de
  per-module mediaan blijft Level 1 (17%); dat is een meet-artefact (de tool
  evalueert elk module-mapje geïsoleerd en root-infra telt daar niet mee).
  De gate is max(per-module-mediaan, root-niveau) ≥ 3 (gebruikersbeslissing
  dec 2026). Resterende L4/L5-gaps: `docs/readiness/README.md` + §10.
- **Fase 6 (polish) is deels afgerond** (dec 2026): 6a security-review ✅
  (`docs/security-review-fase6.md`, één échte bug + fix) · 6b demo-script
  uitgebreid met QR-accept + admin-promotie ✅ · 6c readiness-L3-gate +
  whitelabel-fix ✅ · 6d docs + OpenAPI-snapshots (7 services) 🟡 · 6e
  fase-afsluiting ⬜. Stack-test leverde twee extra bugs op die geen test
  zag (§10.1: seed-admin-property-mapping, auth-admin-route).
- **Fase 2 is afgerond**: users/households/rollen, invites (incl. accept-flow),
  dependents, preferences, login met hh-selectie, token-tweeluik (§4.1.1:
  access 15m + refresh 30d met rotatie) en de auth-check-cache (laag 3) —
  76 tests groen; de volledige compose-stack draait met Flyway V1+V2.
- **Invite-mail is een dev-stub** (logging); mail + QR komt in fase 5 via
  notification-service.
- **Fase 3 is afgerond** (inventory-service: 126 tests, compose + e2e bewezen).
- **Fase 4 is afgerond** (recipe-service: slices 4a–4k, 120 tests; compose + e2e
  bewezen — 25 seed-recepten via de gateway).
- **Fase 5-slice 0 (JWT-trust-retrofit) is afgerond voor de drie bestaande services**
  (auth 83 · inventory 123 · recipe 117 groen; hybrid gateway-model, gebruikersbeslissing
  dec 2026, spec §10). De gateway zelf (JWT-GlobalFilter + strip/inject) is de
  eerstvolgende slice — zolang die er niet is, is het header-model end-to-end nog niet
  bereikbaar. Openstaande aangenomen defaults staan in
  `docs/open-questions-fase4-5.md`.
- **Fase 5 is end-to-end bewezen** (dec 2026): full-stack-e2e groen — register →
  login → huishouden → invite + QR-mail (Mailpit) → item → rule-based menu →
  shopping-lijst → SSE + afvinken → rate-limit. auth-service is inmiddels pure
  issuer (geen RS256-decode meer, §8.56); week-start-defaults menu ↔ shopping-list
  zijn gealigneerd op `previousOrSame(MONDAY)` (§8.58, gebruikersbeslissing). Het
  e2e-script is een demo, nog geen CI-gate (fase 6).

---

## 10. Fase 6 — security-review (slice 6a): wat de review uncovered

De gebruiker vroeg fase 6 op te kappen in slices; de eerste slice was de security-review
(volgorde gekozen door de gebruiker: security → demo → readiness → docs → afsluiting).

**Aanpak**: systematische code-review (security-config's + filters + compose + secrets) i.p.v.
alleen op de bestaande tests vertrouwen. Resultaat: **één échte bug** — maar precies het soort
dat een review vangt en een groene test-suite niet:

- **auth-service miste de /error-permitAll** (§8.62): de nieuwe test
  GatewayAuthFlowTest.userOnAdminPathIs403 (USER op /admin/**) gaf 401 i.p.v. 403 — de
  403 forwardde naar /error, de ERROR-dispatch was anoniem, de entry-point-401 overschreef
  de 403. Fix: .requestMatchers("/error").permitAll() in auth SecurityConfig. Dit is de
  derde variant van hetzelfde forward-fout-patroon (§8.38/§8.44/§8.52) — de les: per-service
  security-config's divergeren, dus een security-test per service (fase 6 kreeg menu,
  shopping-list én auth-expliciet 403/401-bewaking).

- **Test-dekking aangevuld** (gekozen optie "Audit + SECURITY.md + ontbrekende
  security-tests"): nieuwe SecurityFilterChainTest voor menu (8 tests) + shopping-list
  (7 tests) conform het inventory/recipe-patroon (401's zonder/valse/ge-delede headers,
  fail-closed household-context, 403 USER-op-/admin, "door de chain" = 404-with-code); auth
  kreeg 2 admin-tests (403 USER / 200 ADMIN). Totaal na slice 6a: **auth 92 · menu 35 ·
  shopping-list 36 groen** (volledige reactor: 461 tests).

- **Documentatie**: docs/security-review-fase6.md (bevindingen + rest-risico's),
  SECURITY.md herschreven (verouderde "fase 1"-sectie vervangen door het actuele
  JWT-trust-model + dev-beperkingen), AGENTS §8.62 toegevoegd.

**Eerlijk**: de review is statisch (code + compose + tests) — geen pen-testing; de rest-risico's
(dev-secrets, root-containers, rate-limits per instantie) staan expliciet in
docs/security-review-fase6.md §4.


### 10.1 Stack-test: wat end-to-end onthulde (na de 6a-commit)

De gebruiker vroeg de stack te testen vóórdat we naar slice 6b (demo-script) gaan.
Resultaat: de security-fix werkte end-to-end (USER op /admin/** → 403 via de gateway;
spoof-headers dicht; fout-secret op de service-poort → 401), maar de stack-test vond
**twee bugs die geen enkele test zag**:

1. **Seed-admin werd al sinds fase 2 niet aangemaakt** (§8.63): SeedAdminRunner leest
   `auth.admin.email`/`auth.admin.password`, maar die keys stonden niet in de auth-
   application.yml — ADMIN_EMAIL/ADMIN_PASSWORD uit compose werden stilzwijgend genegeerd
   (log: "Geen admin-seed geconfigureerd"). De seed-admin was dus nooit aangemaakt; de
   admin-promotie-flow was onbereikbaar. Fix: `auth.admin.*`-mapping in de yml.
2. **Auth-AdminController had geen gateway-route** (§8.64): /admin/users viel buiten alle
   predicates (/admin/** → inventory-admin → 404). Fix: aparte auth-admin-route
   (Path=/admin/users/**) vóór inventory-admin + GatewayRouteTest-dekking.

Beide bugs zaten in config (yml/compose-predicates), niet in code — precies wat een
stack-test vangt en een test-suite niet. Na de fixes: health 7/7 UP, seeds geladen
(90 producten, 25 recepten), invite + QR-mail + accept-flow + admin-promotie end-to-end
groen (demo-user USER → ADMIN via /admin/users/{id}/role). Lessie (→ ai-use-eerlijkheid):
"tests groen" betekent niet "de stack werkt" — de compose-start is een aparte verificatie-laag.

### 10.2 Slice 6b — demo-script: QR-accept + admin-promotie

Het bestaande e2e-script (fase 5) dekte alles behalve twee spec-demo-onderdelen.
Uitgebreid met:

- **Stap 4b (QR-accept)**: POST `/invites/accept` (de open poort — het QR-pad uit de
  mail) met token + email + wachtwoord → account aangemaakt + tokens + lidmaatschap;
  tweede accept met hetzelfde token → **409** (single-use bewaking).
- **Stap 4c (admin-promotie)**: seed-admin login → USER op `/admin/users` → **403**
  (security-bewaking uit 6a) → promoteer de e2e-user naar ADMIN → terug naar USER
  (demo-state blijft schoon). Credentials via `E2E_ADMIN_EMAIL`/`E2E_ADMIN_PASSWORD`
  met compose-dev-defaults.

Resultaat: **E2E GESLAAGD** — alle 11 stappen (health, register/login, huishouden,
invite+QR, accept+single-use, admin-promotie+403-bewaking, item, menu, lijst, SSE +
COMPLETED, rate-limit) groen op de draaiende stack.

Eerlijk: het script blijft een demo, geen CI-gate (de stack moet draaien; CI-tests
draaien op Testcontainers). De `single-use`-accept en de `403`-bewaking zijn nu
ook in het script bewaking i.p.v. alleen handmatig.

### 10.3 Slice 6c — readiness L3-gate + de whitelabel-bevinding

De gebruiker vroeg of L5 haalbaar is; de analyse (tool-bron bekeken) toonde aan dat
de per-module mediaan (17%, L1) een meet-artefact is: de tool evalueert elk module-mapje
geïsoleerd en root-infra (CI, .editorconfig, CONTRIBUTING, SECURITY.md, workflows) telt
daar niet mee — L2 per module is structureel buiten bereik. Gebruikersbeslissing:
**gate op max(per-module-mediaan, root-niveau) >= L3**, aggregate.mjs meeting nu ook
de root-run.

Uitgevoerde root-fixes (commit b67eb77): LICENSE (MIT), .tool-versions (java 21 +
node 22), .github/CODEOWNERS, .github/copilot-instructions.md, .pre-commit-config.yaml
+ .gitleaks.toml + secret-scan-workflow, package.json + package-lock.json (pint
@kodus/agent-readiness 0.1.3 — de tool die het script al gebruikte; reproduceerbaarheid),
docs/openapi -> docs/api + index.md, ci.yml-regex-fix.

**Tool-bugs ontdekt onderweg (eerlijk gedocumenteerd, geen gaming)**:
- ci-runs-tests-regex heeft \b aan de linkerkant van "./" — "." en ":" zijn beide
  non-word, dus GEEN boundary: "./mvnw verify" matcht NOOIT; "mvn verify" (in de
  comment-regel) matcht wel. De stap draait inderdaad mvn verify (via de wrapper).
- api-docs-criterium: de "docs/api*"-glob matcht met fast-glob NOOIT (alleen bestanden,
  niet de map) — een root-openapi.yaml-pointer deed het criterium passeren.
- linter-criterium detecteert geen Java-linter in een pom (alleen ESLint/Biome/Gradle)
  — Spotless telt dus niet mee; documenteel, niet fixbaar binnen de tool.

Resultaat: root-run niveau 3 (72%), gate GESLAAGD. L5 is technisch haalbaar maar is
bewust uitgesteld (gebruikerskeuze: "L3 nu, L5 later").

**Whitelabel-bevinding** (gemeld door de gebruiker tijdens 6c): de gateway viel terug
op de Spring-Boot-whitelabel-errorpage (text/html) op unmatched paden. Fix:
GatewayErrorConfig (DefaultErrorWebExceptionHandler-erfing -> problem+json). Drie
Boot-4/WebFlux-valkuilen gemeten (§8.65): ServerResponse.body(String) + problem+json
-> UnsupportedMediaTypeException; Jackson2JsonEncoder faalt op Boot 4 (Jackson 3);
setMessageWriters niet via varargs-injectie.

### 10.4 Slice 6d — docs + OpenAPI-snapshots per service

Gebruikersverzoek: "ververs voor elke service de api-documentatie". Uitgevoerd
(commit 77a70ad): springdoc + security-permitAll + OpenApiSnapshotTest + -Popenapi-
profile voor inventory, recipe, menu, shopping-list, notification EN api-gateway
(WebFlux: webflux-artifact-families + WebTestClient-patroon, §8.66/§8.67). 7 snapshots
in docs/api/ + index.md als entrypoint.

**Gateway-probleempad-test** (gebruikersverzoek): alle unmatched paden + bestaande
paden geaudit op de draaiende stack. Bevinding: notification-service (geen
security-chain) toonde whitelabel op unmatched paden — gefixt met
NotificationErrorAdvice + test (§8.68). Services met chain geven een 401 zonder body
(acceptabel: geen leaking). De gateway geeft overal problem+json (code + detail).

Docs (deze slice): README herschreven (status fase 1-6, caching-afweging §5.4
expliciet, seed-data eerlijk = eigen sets, doc-index + e2e-commando), ai-use.md §6
bijgewerkt (readiness-stand, fase-6-status), AGENTS §8.65-69 toegevoegd.

### 10.5 CI-workflows getest (gebruikersverzoek): twee echte bugs + een quirk

De gebruiker vroeg of de GitHub Actions-workflows werkelijk werkten. De eerste run
op de fase-6-push was ROOD — en onthulde twee echte bugs die de lokale suite niet
zag (commit 6bfd040):

1. **Seed-lek** (§8.70): SeedRecipeRunnerTest lekte 25 GECOMMITTEGLOBAL recepten in
   de gedeelde Testcontainers-MySQL naar RecipeRepositoryAdapterTest — lokaal had
   de testorde geluk, in CI draaide de seed-test eerst → 'expected: 0L but was: 25L'.
   Fix: @AfterEach-cleanup (§8.48-patroon). Rood/groen bewezen met
   -Dsurefire.runOrder=alphabetical (CI-orde): zonder fix reproduceren dezelfde
   3 failures, met fix 118 groen.
2. **compose-validate** (§8.71): docker-compose.yml verwijst naar
   tools/dev-jwt-keys/dev-jwt.env — gitignored, dus niet in een verse checkout →
   'env file not found'. Fix: CI-stap genereert het dev-keypair vóór de check.

**GHCR-quirk** (§8.72): de eerste image-push gaf alle 7 jobs 'denied' op
manifest-niveau (layers waren wel geüpload; permissions-block was correct).
Een rerun sloeg wel — transiënte first-push bij net aangemaakte packages.

**Resultaat na fixes**: CI ✓ · Readiness ✓ · Secret scan ✓ (dependency-check is
scheduled-only, niet push-getriggered). Lessie voor de volgende agent: "tests
groen" betekent niet "CI groen" — de CI-run is de enige waarheid; en een
state-lek-repro vereist de CI-test-orde.