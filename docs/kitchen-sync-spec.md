# KitchenSync — Projectspecificatie

> Multi-tenant voedselbeheersysteem per huishouden.
> Back-end: Spring Boot microservices + API Gateway, DDD, shift-left testing, optionele AI-verrijking.
> Documentversie: 1.4 — 2026-12-05 (seed-data & bronnen §12)

---

## 1. Thema & Doel

**KitchenSync** helpt huishoudens voedselverspilling te verminderen door:

- Voedselinventaris bij te houden met houdbaarheidsdata en opslaglocaties
- Bewaarregels af te dwingen (shelf-life per locatie, verboden opslag)
- Automatische herberekening van vervaldatum bij wissel van opslagplaats
- Afvalhistoriek bij te houden (hoeveel/hek/waarom weggegooid)
- Een weekmenu te genereren dat rekening houdt met **aanwezige leden** (co-ouderschap) en hun **preferenties/allergieën**
- Een boodschappenlijst af te leiden uit het weekmenu + voorraad, met **real-time sync**
- E-mailnotificaties wanneer producten dreigen te vervallen
- Een productcatalogus met EAN-barcode (voor barcode-scanning in de app)

### Kernprincipes

- **AI is optionele verrijking, geen dependency.** Elke AI-flow heeft een deterministische, regelgebaseerde fallback (`MENU_ENGINE=auto|rules|llm`).
- **Een menu-item verwijst altijd naar een bekend recept** uit de catalogus — een menu mag geen "vreemde" recepten bevatten.
- **Multi-tenant**: alle domein-data draagt `householdId`; repositories filteren hier altijd op.

---

## 2. Architectuur

### 2.1 Overzicht

```
App (Flutter, apart project)
    │
    ▼
api-gateway :8084  (Spring Cloud Gateway)
    │  JWT-validatie (RS256) · rate limiting · routing · SSE passthrough
    │  alles vereist JWT behalve register/login/accept (geen identificatie bekend)
    │  /admin/** → USER + role=ADMIN   /internal/** → X-Internal-Secret
    │
    ├──► auth-service :8080           (PostgreSQL)  Identity & Household (+ globalRole)
    ├──► inventory-service :8081      (MongoDB)     Food Catalog + Inventory (+ admin catalogus)
    ├──► recipe-service :8082         (MySQL)       Recipe (+ admin catalogus)
    ├──► menu-service :8083           (MySQL)       Menu
    ├──► shopping-list-service :8085  (PostgreSQL)  Shopping List
    └──► notification-service :8086   (stateless)   Notifications → SMTP (Mailpit in dev)

Service-to-service (niet publiek gerouteerd, header X-Internal-Secret):
    menu            ──► auth         (leden + dieetprofielen incl. dependents)
    menu            ──► recipe       (catalogus voor selectie)
    shopping-list   ──► recipe       (ingredienten van menu-recepten)
    shopping-list   ──► inventory    (beschikbare voorraad)
    inventory       ──► notification (expiring digest)
    auth            ──► notification (invite mail + QR)
    shopping-list   ──► SSE-broadcast naar cliënten (real-time)
```

### 2.2 Microservices & Databanken

| Service | Technologie | Database | Verantwoordelijkheid |
|---|---|---|---|
| **api-gateway** | Spring Cloud Gateway | — | Routing, JWT-filter, rate limiting (2.5), SSE passthrough |
| **auth-service** | Spring Boot | PostgreSQL `auth_db` | Registratie/login/JWT, households, rollen (huishouden + **globalRole**), invitaties (mail+QR), dependents, preferenties, admin-rolbeheer |
| **inventory-service** | Spring Boot | MongoDB `inventory_db` | Productcatalogus (EAN, **scope governance**), items, opslagregels, vervalherberekening, afvalhistoriek, expiring-scheduler, `/admin`-producten |
| **recipe-service** | Spring Boot | MySQL `recipe_db` | Receptcatalogus (**scope governance**), AI-receptgeneratie (optioneel), `/recipes/available` (altijd rule-based), `/admin`-recepten |
| **menu-service** | Spring Boot | MySQL `menu_db` | Weekmenu's, AI-/rule-based selectie uit receptcatalogus, aanwezigheid per request |
| **shopping-list-service** | Spring Boot | PostgreSQL `shopping_db` | Lijsten (auto uit menu + handmatig), afvinken, SSE real-time sync |
| **notification-service** | Spring Boot | — (stateless) | E-mail opstellen/verzenden via SMTP; Mailpit in dev; QR genereren |

**Infra in docker-compose**: 4 Spring-services + gateway + notification, PostgreSQL (2 DB's), MySQL (2 DB's), MongoDB, Mailpit.

### 2.3 Bounded Contexts & Context Map

```
┌───────────────────────────────┐
│ IDENTITY & HOUSEHOLD          │  users, households, roles, invites,
│ (auth-service, PostgreSQL)    │  dependents, preferences
└──────────┬────────────────────┘
           │ Supplier (dieetprofielen) → MENU; Owner (huishouden) → INVENTORY
           ▼
┌────────────────────┐  OHS   ┌───────────────────────────────┐
│ FOOD CATALOG       │◄────────│ INVENTORY                      │
│ (catalogus-        │        │ items, opslaglocatie, verval,   │
│ collectie in       │        │ afvalhistoriek                 │
│ inventory-service) │        └──────────┬────────────────────┘
└──────────┬─────────┘                   │ Supplier (voorraad) → SHOPPING-LIST
           │ OHS (ingredienten)          │
           ▼                             ▼
┌────────────────────┐        ┌───────────────────────────────┐
│ RECIPE             │◄───────│ MENU                           │
│ (recipe-service)   │ OHS    │ menu's, menu-items → recipeId  │
│ recepten +         │(catalogus)│ presentMemberIds/presentDependentIds │
│ rating             │        └──────────┬────────────────────┘
└────────────────────┘                   │ Customer (weekmenu) → SHOPPING-LIST
                                         ▼
                              ┌───────────────────────────────┐
                              │ SHOPPING LIST                  │
                              │ lijsten, items, afvinken, SSE  │
                              └───────────────────────────────┘

QUOI:  recipe ↔ menu → OHS (menu consumeert catalogus-recepten)
       shopping-list ↔ menu/recipe/inventory → Customer/Supplier
       alles → NOTIFICATIONS → Publisher/Subscriber via REST-events
```

Regels:

- **RECIPE en MENU zijn aparte bounded contexts én aparte microservices.** Een `MenuItem` bevat een `RecipeId` (UBL uit Recipe-context), nooit de receptinhoud.
- **FOOD CATALOG is een aparte context binnen inventory-service** (andere collectie, andere module); de catalogus is een Open Host Service die zowel inventory als recipe consumeren.
- **SHOPPING-LIST is een afgeleide context**: de lijst wordt berekend (menu → ingredienten − voorraad) en aangevuld met handmatige items.
- **CATALOGUS-GOVERNANCE** is een dwarslaags concern (geen eigen context): catalog-entries (products én recipes) hebben een **scope** (`GLOBAL | PENDING | HOUSEHOLD`). De ADMIN-rol (globaal, gemanaged door auth-service) beoordeelt de submit-queue en promoot entries naar GLOBAL. Admin-endpoints zijn verspreid over de services die de data bezitten (inventory voor products, recipe voor recipes); alleen de gateway checkt de ADMIN-claim.

### 2.4 Monorepo-structuur

```
KitchenSync-be/
├── README.md                        ← thema, schema, services, uitbreidingen, agent-readiness score
├── AGENTS.md                        ← AI-agent context (L5-readiness)
├── CONTRIBUTING.md
├── .editorconfig
├── docker-compose.yml
├── .env.example
├── pom.xml                          ← parent POM (dependency management)
├── docs/
│   ├── kitchen-sync-spec.md         ← dit document
│   ├── ai-use.md                    ← beschrijving agentic AI-gebruik
│   ├── ubiquitous-language.md       ← domeintermen
│   └── seed-attribution.md          ← databronnen + licenties (OFF, TheMealDB)
├── tools/
│   └── seed-generator/              ← fetch-scripts + mapping + generator (§12.6)
├── api-gateway/
│   ├── README.md                    ← agent-readiness per module
│   ├── Dockerfile
│   ├── pom.xml
│   └── src/main/java/com/kitchensync/gateway/
├── auth-service/
│   ├── README.md
│   ├── Dockerfile
│   ├── pom.xml
│   └── src/main/java/com/kitchensync/auth/
│       ├── domain/                  ← entities, VOs, domain events, repository-interfaces
│       ├── application/             ← use-cases, DTO's, mappers, engine-strategie
│       └── adapter/
│           ├── in/                  ← REST-controllers
│           └── out/                 ← repository-impl (Spring Data), clients
├── inventory-service/               ← idem, contexts: catalog + inventory
├── recipe-service/
├── menu-service/
├── shopping-list-service/
└── notification-service/
```

### 2.5 DDD-pakketstructuur (per service)

```
com.kitchensync.<context>.
├── domain/         ← Zuiver domein: entiteiten, value objects, domeinevents,
│                      repository-INTERFACES. Afhankelijk van niets extern.
├── application/    ← Use-cases (services), DTO's, mappers, strategie-selectie
├── adapter/
│   ├── in/         ← REST controllers, event handlers
│   └── out/
│       ├── persistence/  ← Spring Data implementaties van repository-interfaces
│       └── clients/      ← HTTP-clients naar andere contexts (contract-first)
```

**ArchUnit-regels** (shift-left, geforceerd in tests):

1. `domain` mag niet importeren uit `application` of `adapter`
2. `application` mag niet importeren uit `adapter`
3. `adapter.in` mag niet direct naar `adapter.out` (alleen via `application`)
4. Repositories filteren altijd op `householdId` (tenant-isolatietest)

### 2.6 Communicatie

- **Alles directe REST** tussen services (geen message broker).
- Interne routes: `/internal/**`, beveiligd via gedeelde header `X-Internal-Secret`; de gateway routet `/internal/**` nergens naar buiten.
- **SSE** voor real-time boodschappenlijst: `GET /api/shopping-lists/{id}/stream` (gateway laat SSE door).
- **Domain events in-proces** (Spring `ApplicationEventPublisher`) voor interne reacties (bijv. `MenuItemAdded` → hint naar shopping-list).
- **Caching** (zie §5.4): Caffeine in-process, TTL 300s; caching hoort in `adapter.out` (clients + repositories), nooit in het domein.

---

## 3. Domeinmodellen

### 3.1 Ubiquitous language (top-level)

| Term | Betekenis |
|---|---|
| `User` | Account met login; kan lid zijn van meerdere households |
| `Household` | Tenant; huishouden dat de keuken deelt |
| `Member` | Volwassen lid (User) van een household, met rol |
| `Dependent` | Kind zonder profiel/account; voorkeuren bijgehouden door leden |
| `PresentMembers` | **Per request** meegegeven: wie is deze week aanwezig |
| `Recipe` | Bekend recept uit de catalogus |
| `MenuItem` | Verwijzing naar `Recipe` + dag + porties |
| `Item` | Voedselitem in de voorraad van een household |
| `Product` | Catalogus-product (EAN-13, bewaarregels) |
| `StorageRule` | Shelf-life per opslaglocatie + verboden combinaties |
| `DiscardedItem` | Historiek-record met reden (EXPIRED / SPOILED / OTHER) |
| `ShoppingList` | Afgeleide lijst uit menu + voorraad + handmatig |
| `ExpiringDigest` | E-mailnotificatie voor items die binnen N dagen verlopen |
| `Admin` | Gebruiker met `globalRole=ADMIN`; beheert en promoot globale catalogus-entries |
| `Submission` | Private catalogus-entry ingediend ter goedkeuring (`scope=PENDING`) |
| `Fork` | Privé kopie van een GLOBAL entry, aanpasbaar door het eigen huishouden |
| `Scope` | Zichtbaarheid van een catalog-entry: `GLOBAL \| PENDING \| HOUSEHOLD` |

### 3.2 Identity & Household (auth-service, PostgreSQL)

```
users            (id, email, password_hash, display_name, global_role: USER|ADMIN, created_at)
households       (id, name, created_by_user_id, created_at)
user_households  (user_id, household_id, role: OWNER|MEMBER, joined_at)   ← user kan in meerdere households
invites          (token, household_id, email, role, created_by, status: PENDING|ACCEPTED|REVOKED,
                  expires_at)                                              ← TTL 7d, single-use
dependents       (id, household_id, name, birth_year?, allergens[], preferences[], notes,
                  managed_by_user_id)
member_preferences (user_id, household_id, allergens[], preferences[], dislikes[])
refresh_tokens   (id, user_id, household_id, token_hash, expires_at, revoked_at, created_at)
                                                                   ← zie §4.1.1 token-tweeluik
```

### 4.1.1 Token-tweeluik (access + refresh)

Auth gebruikt een **tweeluik**, geen single long-lived JWT:

- **Access-token**: het bestaande RS256-JWT (claims: sub, email, role, hh, hhRole). TTL **15 min**
  (`auth.jwt.access-ttl`). De enige token waar services mee authoriseren.
- **Refresh-token**: géén JWT maar een **cryptografisch random token** (256 bit, base64url). De server
  is de single source of truth voor geldigheid; in de DB staat uitsluitend de **SHA-256-hash**
  (een gelekte database levert geen bruikbare tokens op). TTL **30 dagen** (`auth.jwt.refresh-ttl`),
  bound aan `user_id + household_id`: een token uitgegeven voor huishouden A levert geen access-token
  voor huishouden B op (tenant-bewaking, sluit aan bij de `hh`-claim).

**Single-use met rotatie**: `POST /auth/refresh` verwisselt een geldige refresh-token voor een nieuwe
access- én refresh-token; de gebruikte token wordt tegelijk ge revoket. Een hergebruikte (al
geroteerde) token wordt afgewezen — zo is token-replay zichtbaar.

**Revocation**: bij `POST /auth/logout`, bij verwijdering van een lid uit een huishouden
(`DELETE /api/households/{id}/members/...`), en bij een globalRole-wijziging door een admin.

**Opschoon**: verlopen tokens worden lazy weggeruimd bij refresh en door een periodieke sweep; er is
geen aparte scheduler-service nodig.

- `global_role` wordt meegegeven als JWT-claim (`role`); de gateway uses hem voor `/admin/**`.
- Seed-admin: `ADMIN_EMAIL` / `ADMIN_PASSWORD` uit `.env`; auth-service maakt/zet het account bij eerste start (upsert).
- Admin kan rollen toekennen: `POST /admin/users/{userId}/role` `{role: USER|ADMIN}`.

### 3.3 Food Catalog + Inventory (inventory-service, MongoDB)

```
products (catalogus, collection `products`)
  { _id, ean13, name, category, description,
    scope: GLOBAL|PENDING|HOUSEHOLD,
    ownerHouseholdId,                       ← nullable (null bij GLOBAL)
    submittedByUserId, submittedAt,         ← audit van de submit-queue
    rejectionReason,                        ← bij afkeuring door admin
    storageRules: [ { location: FRIDGE|FREEZER|PANTRY, shelfLifeDays, maxDays? } ],
    forbiddenLocations: [FREEZER],          ← bv. eieren
    defaultLocation,
    forkedFromProductId }                   ← herkomst bij fork
  → seed ±80 GLOBAL producten incl. EAN-13

items (collection `items`)
  { _id, householdId, productId?, name?, quantity, unit,
    location: FRIDGE|FREEZER|PANTRY,
    expiryDate,                             ← herberekend bij location-wijziging
    addedAt, status: IN_USE|DISCARDED }

discardHistory (collection `discard_history`)
  { _id, householdId, productId?, name, quantity, unit,
    reason: EXPIRED|SPOILED|OTHER, discardedAt }
```

**Effectieve catalogus-query** (repository-laag, altijd):
`{ $or: [ { scope: "GLOBAL" }, { ownerHouseholdId: mijnHousehold } ] }`
→ GLOBAL + privé HOUSEHOLD + eigen PENDING. `ean13` is uniek binnen deze effectieve set.

**Bewaarregel-logica**:
- `expiryDate` bij aanmaken = `today + shelfLifeDays(location)`.
- Bij location-wijziging: `expiryDate` herberekenen met nieuwe regel (vlees: koelkast 3 d ↔ vriezer 180 d).
- `forbiddenLocations` → `422 Unprocessable` bij violatie (eieren nooit in vriezer).

### 3.4 Recipe (recipe-service, MySQL)

```
recipes            (id, name, description, servings, is_ai_generated,
                    scope: GLOBAL|PENDING|HOUSEHOLD,      ← vervangt household_id nullable
                    owner_household_id nullable,
                    submitted_by_user_id, submitted_at, rejection_reason)
recipe_ingredients (recipe_id, product_ean13, quantity, unit)   ← ean13 verwijst naar
                                                                   effectieve catalogus
recipe_tags        (recipe_id, tag)                       ← bv. KIDS, VEGETARIAN, QUICK
ratings            (id, recipe_id, household_id, score 1-5, comment)
```

**Effectieve catalogus-query**: `{ scope = 'GLOBAL' OR owner_household_id = mijnHousehold }` — idem §3.3.

### 3.5 Menu (menu-service, MySQL)

```
menus     (id, household_id, week_start, engine: RULES|LLM, created_at)
menu_items(id, menu_id, day_of_week, recipe_id,   ← FK → recipes (Recipe-context UBL)
           servings, note)
```

### 3.6 Shopping List (shopping-list-service, PostgreSQL)

```
shopping_lists (id, household_id, week_start, status: DRAFT|ACTIVE|COMPLETED,
               generated_from_menu_id nullable, created_at)
list_items     (id, list_id, name, quantity, unit,
               source: MENU|RECIPE|MANUAL, product_ean13 nullable,
               checked_off, checked_by nullable, checked_at nullable)
```

### 3.7 Notifications (notification-service, stateless)

Geen DB. Ontvangt events via REST en verstuurt:

- `ExpiringItemsEmail` — HTML-digest van items die binnen N dagen verlopen
- `InviteEmail` — uitnodigingslink + **QR-code** (QR-payload = accept-URL; gegenereerd in deze service)
- `SubmissionEmail` — nieuwe PENDING catalogus-entry → ADMIN (" bekijk in admin"); bij afkeuring → submitter met reden

---

## 4. API-Contracten (gateway-routes)

### 4.1 Auth

| Methode | Pad | Auth | Beschrijving |
|---|---|---|---|
| POST | `/auth/register` | open* | Nieuw account |
| POST | `/auth/login` | open* | → access-token (JWT RS256, TTL 15m) + refresh-token (30d); household-selectie bij multi-household |
| POST | `/auth/refresh` | open* | `{refreshToken}` → nieuwe access + nieuwe refresh-token (rotatie; oude wordt ge revoket) |
| POST | `/auth/logout` | open* | `{refreshToken}` → token revoket |
| GET | `/auth/me` | JWT | Huidige user + huishoudens + rollen |
| POST | `/api/households` | JWT | HH aanmaken → maker = OWNER |
| GET | `/api/households` | JWT | Waaronder ik lid ben |
| GET | `/api/households/{id}` | JWT (MEMBER+) | Details |
| POST | `/api/households/{id}/invites` | JWT (MEMBER+) | `{email, role: MEMBER}` → token, TTL 7d, mail+QR verstuurd |
| GET | `/api/households/{id}/invites` | JWT (MEMBER+) | Openstaande uitnodigingen |
| DELETE | `/api/households/{id}/invites/{token}` | JWT (MEMBER+) | Intrekken |
| DELETE | `/api/households/{id}/members/{userId}` | JWT (OWNER) | Lid verwijderen |
| DELETE | `/api/households/{id}/members/me` | JWT | Zelf vertrekken |
| GET/PUT | `/api/households/{id}/preferences` | JWT (MEMBER+) | Eigen allergieën/preferenties |
| POST | `/api/households/{id}/dependents` | JWT (MEMBER+) | Kind zonder profiel aanmaken |
| PUT/DELETE | `/api/households/{id}/dependents/{id}` | JWT (MEMBER+) | Kind-profiel beheren |
| POST | `/invites/accept` | open* | `{token, …}` → account koppelen of registreren → MEMBER |

\* "open" = geen JWT vereist omdat er nog geen identificatie bekend is (zie §4.7 auth-model).

### 4.2 Admin (alleen globalRole=ADMIN, via `/admin/**`)

| Methode | Pad | Service | Beschrijving |
|---|---|---|---|
| GET | `/admin/submissions?type=PRODUCT\|RECIPE&status=PENDING` | inventory / recipe | Submit-queue over beide catalogustypes (gateway aggregaat of 2 calls) |
| POST | `/admin/submissions/products/{id}/approve` | inventory | `scope=HOUSEHOLD/PENDING → GLOBAL` |
| POST | `/admin/submissions/products/{id}/reject` | inventory | Terug naar `HOUSEHOLD` + `{reason}` (notification → submitter) |
| POST | `/admin/submissions/recipes/{id}/approve` | recipe | Idem voor recepten |
| POST | `/admin/submissions/recipes/{id}/reject` | recipe | Idem |
| POST | `/admin/products` | inventory | Direct GLOBAL product aanmaken (catalogus-expansie) |
| PUT | `/admin/products/{id}` | inventory | GLOBAL product wijzigen (shared truth) |
| POST | `/admin/recipes` | recipe | Direct GLOBAL recept aanmaken |
| PUT | `/admin/recipes/{id}` | recipe | GLOBAL recept wijzigen |
| GET | `/admin/users` | auth | Alle gebruikers (pagination, zoek) |
| POST | `/admin/users/{userId}/role` | auth | `{role: USER\|ADMIN}` toekennen |

### 4.3 Inventory

| Methode | Pad | Beschrijving |
|---|---|---|
| GET | `/api/items` | Voorraad van actief household (filter: `location`, `expiringWithin`) |
| POST | `/api/items` | Item toevoegen (EAN → product-regels toepassen) |
| PATCH | `/api/items/{id}` | Kwantiteit, locatie (→ verval herberekenen; 422 bij forbidden location) |
| POST | `/api/items/{id}/discard` | `{reason}` → afvalhistoriek |
| GET | `/api/waste/summary` | Stats: totaal, per maand, per categorie |
| GET | `/api/catalog/products` | Effectieve catalogus (GLOBAL + eigen); paginatie, zoekfilter, `scope`-filter |
| GET | `/api/catalog/products/{ean13}` | Product + bewaarregels (barcode-scan) |
| POST | `/api/catalog/products` | Nieuw **privé** product (`scope=HOUSEHOLD`) |
| POST | `/api/catalog/products/{id}/submit-for-review` | `scope=HOUSEHOLD/PENDING → PENDING`; notify ADMIN |
| POST | `/api/catalog/products/{id}/fork` | Kopie van GLOBAL entry → eigen `HOUSEHOLD`-entry (`forkedFromProductId`) |

### 4.4 Recipe

| Methode | Pad | Beschrijving |
|---|---|---|
| GET | `/api/recipes` | Effectieve catalogus (GLOBAL + eigen); filter op tag/allergeen/scope |
| GET | `/api/recipes/{id}` | Details incl. ingredienten |
| POST | `/api/recipes` | Handmatig recept → eigen `HOUSEHOLD`-entry |
| POST | `/api/recipes/generate` | AI-generatie → **eigen HOUSEHOLD-entry** (`is_ai_generated=true`); optioneel: `itemIds` als input |
| POST | `/api/recipes/{id}/submit-for-review` | Indienen ter goedkeuring (`PENDING`); notify ADMIN |
| POST | `/api/recipes/{id}/fork` | Kopie van GLOBAL recept → eigen HOUSEHOLD-entry |
| GET | `/api/recipes/available` | **Altijd rule-based**: welk bestaand recept past best bij huidige voorraad (`missingOnly=true`) |
| POST | `/api/recipes/{id}/ratings` | Beoordeling |

### 4.5 Menu

| Methode | Pad | Beschrijving |
|---|---|---|
| POST | `/api/menus/generate` | Zie payload hieronder |
| GET | `/api/menus/next-week` | Actief weekmenu met receptdetails |
| PATCH | `/api/menus/{id}/items/{itemId}` | Dag/porties wijzigen |
| DELETE | `/api/menus/{id}/items/{itemId}` | Item verwijderen |

```json
POST /api/menus/generate
{
  "weekStart": "2026-12-08",
  "presentMemberIds": ["uh-1"],          // volwassen leden, per request
  "presentDependentIds": ["dep-1"],      // kinderen zonder profiel
  "mustUseItemIds": ["i-2", "i-5"],      // optioneel: "verbruik eerst"
  "engine": "auto"                       // auto | rules | llm
}
```

### 4.6 Shopping List

| Methode | Pad | Beschrijving |
|---|---|---|
| POST | `/api/shopping-lists/generate` | Auto uit dit-weeks menu − voorraad (+ `mustUseItems`) |
| POST | `/api/shopping-lists/{id}/items` | Handmatig item |
| PATCH | `/api/shopping-lists/{id}/items/{itemId}` | `{checkedOff}` — persist + **SSE-broadcast** |
| DELETE | `/api/shopping-lists/{id}/items/{itemId}` | Item verwijderen (SSE-broadcast) |
| GET | `/api/shopping-lists/{id}` | Lijst + items (met source-flag) |
| GET | `/api/shopping-lists/{id}/stream` | **SSE**: `LIST_ITEM_ADDED/UPDATED/REMOVED`, `LIST_COMPLETED` |

### 4.7 Interne API's (X-Internal-Secret, niet via gateway)

| Service | Pad | Doel |
|---|---|---|
| auth | `GET /internal/households/{id}/diet-profiles` | Alle leden + dependents met allergieën/preferenties |
| recipe | `GET /internal/recipes?ids=…` | Receptdetails (ingredienten, allergenen) voor menu-selectie |
| recipe | `GET /internal/recipes/search?ingredients=…` | Catalogus-search voor AI-prompt context |
| inventory | `GET /internal/items?householdId=…` | Voorraad voor shopping-list berekening |
| notification | `POST /internal/emails/expiring` | Digest-verzoek |
| notification | `POST /internal/emails/invite` | Invite met QR |
| notification | `POST /internal/emails/submission` | Nieuwe/PENDING submit → notify ADMIN; afkeuring → notify submitter |
| auth | `GET /internal/users/{id}/role` | globalRole-check (indien nodig achter interne route) |

**Gateway-randvoorwaarden**:

- **Auth-model**: alle endpoints vereisen een geldig JWT (RS256, bearer), behalve:
  - endpoints zonder bekende identificatie — `POST /auth/register`, `POST /auth/login`, `POST /auth/refresh`, `POST /auth/logout`, `POST /invites/accept` — (de enige open poorten; er is nog geen account/bekende identiteit). `refresh` en `logout` authenticeren zich met het refresh-token zelf (zie §4.1.1), dus die hebben géén access-token nodig;
  - `/internal/**` (service-to-service via `X-Internal-Secret`; van buitenaf → `404`).
- **JWT-trust (beslissing dec 2026, §10 "JWT-trust")**: de gateway valideert het RS256-JWT één keer en stuurt de claims door als headers (`X-User-Id`, `X-Household-Id`, `X-Role`) plus `X-Gateway-Secret`. Services trusten die headers maar verifiëren de gateway via de secret-header; ze decoden het JWT zelf niet meer. De fase-2/3-services (auth/inventory/recipe) decodeerden nog zelf — retroactief omgebouwd in fase 5 (of bewust als afgeleefde tweeneed gemarkeerd; zie docs/handoff-next.md).
- **`/admin/**`**: vereist geldig JWT **plus** `role=ADMIN`-claim (403 anders) — rolcheck bovenop de JWT-check.
- **Huishouden-context**: mutaties/queries binnen een huishouden vragen `X-Household-Id` (gevalideerd tegen de token-claims van de user).
- **Rate limiting**: 100 req/min per IP op `/api/**`, 10 req/min op `/auth/login`, 30 req/min op `/admin/**`.

---

## 5. AI-architectuur & Fallback

### 5.1 Strategie

```
MenuGenerationStrategy (interface, application-laag)
    ├── RuleBasedMenuStrategy   ← deterministisch, altijd beschikbaar
    └── LlmMenuStrategy         ← OpenAI-compatibel endpoint, optioneel

Config: MENU_ENGINE = auto (default) | rules | llm
auto: probeer LLM (timeout 15s) → fout/timeout/geen sleutel → RuleBased, naadloos
```

`LlmClient`-interface (port) + implementatie tegen `LLM_BASE_URL` / `LLM_API_KEY` (OpenAI-compatibel: lokale router, OpenAI, Groq, …). Prompt & response-parsing in `adapter.out.clients`; de **use-case zelf is engine-agnostic**.

### 5.2 Rule-based weekmenu-scoring

```
score(recipe, household, presentMembers, inventory) =
  −1000  allergeen van aanwezig lid/dependent in ingredienten    (hard filter)
  −500   "dislike"-tag aanwezig                                  (hard filter)
  +30    per ingredient in voorraad                              (minder inkopen)
  +40    per voorraad-item dat binnen 5 dagen verjaalt           (verbruik-eerst)
  +10    per zachte voorkeurstag (bv. KIDS als kind aanwezig)
  +15    recept niet in menu van deze maand                      (variatie)

Selectie: hoogste score per dag + diversiteitsregel (zelfde recept max 1× per week).
```

### 5.3 AI-receptgeneratie zonder LLM

`POST /recipes/generate` zonder LLM-engine geeft het **bestaande** best passende recept terug uit de catalogus (`/recipes/available`-logica, 3/5 ingredienten aanwezig) met `409 RecipeNotGenerated`-achtige melding in metadata. Geen gefingeerde recepten — consistent met "menu verwijst alleen naar catalogus".

### 5.4 Caching-strategie

**Principe**: Caffeine in-process caches, TTL **300s**. Caching hoort in `adapter.out` (clients + repositories), nooit in het domein — het domein blijft puur en testbaar.

| # | Laag | Locatie | Key | Opmerking |
|---|---|---|---|---|
| 1 | **Uitgaande client-calls** (menu→auth/recipe/inventory; shopping-list→recipe/inventory) | `adapter.out.clients` van de aanroepende service | request-params | Bespaart de duurstste calls: dieetprofielen, catalogus-search, voorraad-snapshot |
| 2 | **Server-side catalogus** (`GET /catalog/products`, `GET /recipes`) | inventory-service / recipe-service | scope-context (householdId of admin) | Effectieve-catalogus-queries |
| 3 | **Auth-household-check** ("wat mag user X uit huishouden Y zien") | auth-service bij validatie | `userId:householdId` | Dekt elke `X-Household-Id`-validatie — de hotpath |

**Verversing (cache-aside + invalidatie):**

- **Eigen cache** (laag 2): mutatie (admin-promotie, fork, product-/receptwijziging) invalidatert de eigen service-cache direct (`@CacheEvict`).
- **Klant-caches** (laag 1, 3): laten we via TTL verlopen — een mutatie is max 5 min oud. Dit is een **bewuste afweging** (geen invalidatie-events over de servicegrens, geen extra infra); de README legt dit expliciet uit.
- **Nooit gecast** (data-intiteit / real-time): `GET /waste/summary`, de SSE-stream, afvalhistoriek, `POST`-mutaties zelf.

**Config**: `CACHE_TTL_SECONDS=300` (env-var, default 300); per-laag in-/uitschakelbaar via properties.

**Testen**: cache-key/TTL geconfigureerd → unit-test roept repository-stub 2× aan en asserteert dat de 2e call de stub niet meer raakt (spy); invalidatie-test na mutatie asserteert verse data.

---

## 6. Testing-strategie (shift-left)

| Laag | Techniek | Omvang |
|---|---|---|
| Domein | JUnit 5 pure unit tests, geen mocks van eigen domein | per context: bewaarregels, scoring-engine, tenant-filter |
| ArchUnit | Lagenregels (§2.5) + naamgevingsconventies | alle services |
| Applicatie | JUnit 5 + Mockito, `LlmClient` gestubd | use-cases incl. fallback-pad |
| Integratie | **Testcontainers** (PostgreSQL, MongoDB, MySQL) vanaf eerste feature | repositories + controllers |
| Contract | Client-interfaces contract-first, stubs in tests | service-to-service |
| E2E-manueel | docker-compose + `http`/`curl` demo-script | hoofdstroom: invite → QR-accept → item → menu → lijst → SSE |

**CI-gates** (GitHub Actions): `mvn verify` (tests + ArchUnit + spotless:check), docker-build per module, `@kodus/agent-readiness --ci --min-level 3`.

---

## 7. Delivery

- **Docker**: per module een `Dockerfile` (multi-stage: build met Maven-wrapper, run met `eclipse-temurin:21-jre`).
- **docker-compose.yml**: alle services + PostgreSQL 18 (`auth_db`, `shopping_db`) + MySQL 8.4 LTS (`recipe_db`, `menu_db`) + MongoDB 8.0 + Mailpit; healthchecks + `depends_on: condition: service_healthy` (voorkomt de restart-problemen uit het voorbeeld-POC); env-vars via `.env` (geen hardcoded credentials); **alle image-tags gepind op major.minor** (geen `latest`).
- **GitHub Actions**: per push → build + test + image-build; taggen op main; readiness-gate.
- **Agent Readiness (doel L3–L4)**: per-module README, `AGENTS.md`, `CONTRIBUTING.md`, `.editorconfig`, spotless-formatter, Testcontainers, security-policy, secrets-detection, dependency-updates (Dependabot), readiness-CI-gate.

---

## 8. Mapping naar de schoolopdracht

| Eis | Implementatie | Status |
|---|---|---|
| ≥3 Spring Boot microservices + API Gateway | 6 services + gateway | ✔ ruimschoots |
| ≥3 GET, ≥2 POST op gateway | §4: ruim 20 GET, ruim 15 POST | ✔ |
| ≥1× MongoDB | inventory-service | ✔ |
| ≥1× SQL | PostgreSQL (auth, shopping) + MySQL (recipe, menu) | ✔ |
| Unit & integration testing | §6 (JUnit + Mockito + Testcontainers + ArchUnit) | ✔ |
| Documentatie & Agent Readiness L2+ | README + per-module README + AGENTS.md + docs/ | ✔ doel L3–L4 |
| Beschrijving Agentic AI-gebruik | `docs/ai-use.md` | ✔ |
| Docker containers per API + gateway | Dockerfiles + compose | ✔ |
| Automatische build via GitHub Actions | workflow per module | ✔ |
| Deployment via Docker Compose | docker-compose.yml | ✔ |
| **2.3 Eigen auth-service (+25%)** | auth-service met JWT, rollen, invites, dependents | ✔ |
| **2.5 Rate limiting (+5%)** | Spring Cloud Gateway RequestRateLimiter | ✔ |
| **2.6 Eigen inbreng** | AI-receptcatalogus, AI-weekmenu (co-ouderschap + preferenties), verval-mail + QR, afvalhistoriek, bewaarregels, EAN-catalogus/barcode, real-time boodschappenlijst, rule-based fallback, admin-governance (submit-queue + promotie + fork), **caching (Caffeine, TTL 300s)** | ✔ |
| 2.2.x K8s-keten | uitgesloten (beslissing) | ✘ (bewust) |

---

## 9. Faseplan

| Fase | Leverbaar | Volume |
|---|---|---|
| **1. Scaffold** | Maven-aggregator, 7 modules, docker-compose met DB's + Mailpit, parent POM, spotless, ArchUnit-template, AGENTS.md, **Caffeine-config-template**, CI-skeleton groen | klein |
| **2. auth-service** | users (+`globalRole` + seed-admin), households, rollen, invites (token + mail + QR via notification stub), dependents, preferences, JWT (`role`-claim) + **token-tweeluik (access 15m / refresh 30d, §4.1.1)**, **auth-household-check-cache (laag 3)**, Flyway-migraties; unit + Testcontainers | gemiddeld+ |
| **3. inventory-service** | catalogus-seed (±80 GLOBAL EAN-producten), **scope-model + submit-queue + fork**, items, bewaarregels + herberekening, afvalhistoriek + stats, expiring-scheduler → notification, `/admin`-producten, **catalogus-cache (laag 2)** | groot |
| **4. recipe-service** | catalogus (+scope/submit/fork), ratings, AI-generatie (optioneel) + available-filter, `/admin`-recepten, **catalogus-cache (laag 2)** | groot |
| **5. menu + shopping-list + notification** | rule-based engine + LLM-engine met fallback, SSE-stream, digest-mail, invite-mail, submission-mails, `/admin/**`-route + ADMIN-claim-check + rate limit, **client-caches (laag 1)**; full stack-end-to-end | groot |
| **6. Polish** | README-schema (incl. caching-afweging), docs/ai-use.md afronden, agent-readiness-gate, demo-script (QR-accept + live-lijst + admin-promotie-flow), security-review | klein |

---

## 10. Beslissingslog (samengevat)

| Beslissing | Choice | Rationale |
|---|---|---|
| Auth | Eigen auth-service (2.3) | +25%, geen externe afhankelijkheid, dekt SQL-eis |
| AI-fallback | Rule-based engine + auto-switch | Demo faalt nooit op AI; deterministisch testbaar; shift-left |
| Aanwezigheid | Per request (`presentMemberIds`/`presentDependentIds`) | Co-ouderschap exact per week; geen schedule-engine nodig |
| Recept vs. menu | Aparte contexts én services; MenuItem → RecipeId | Dijkte domeingrens; structurele consistentie |
| Kinderen | `Dependent` zonder account, beheerd door leden | Kind heeft geen login nodig; voorkeuren tellen mee in menu-AI |
| Invitaties | E-mail-link + QR (Mailpit in dev) | Mooie demo; QR past bij mobile app |
| Rollen | OWNER + MEMBER | Simpelijk, duidelijk permissiemodel |
| Real-time | SSE (geen WebSocket) | Eénrichting genoeg; simpler; gateway-vriendelijk |
| Communicatie | Directe REST + in-process events | Geen broker nodig; laag complexiteitsprofiel |
| Admin | GlobalRole op user (niet per household); endpoints verspreid over inventory/recipe; submit-queue met approve/reject; GLOBAL entries: alleen lezen + forken | Governance zonder extra service; data blijft in eigen context; fork vermijdt sync-conflicten |
| Caching | Caffeine in-process, TTL 300s; 3 lagen (clients, server-side catalogus, auth-check); eigen-cache direct invalidatie, klant-caches via TTL; waste/SSE nooit gecast | Bespaart hotpaths zonder Redis/broker; domein blijft puur (cache in adapter.out); TTL-veroudering bewust geaccepteerd |
| Token-model | Tweeluik: RS256 access-token 15m + random refresh-token 30d (hash in DB, single-use met rotatie) | Een long-lived JWT is niet te revokeren; de refresh-token is server-side controleerbaar en rotatie maakt token-replay zichtbaar. Bound aan user+household → geen tenant-sprong |
| Stack-versies | Spring Boot **4.1.x** + Spring Cloud **2025.1 (Oakwood)** + Java **21 LTS** + Lombok **1.18.48** | OSS-support tot jul 2027 ruim na inlevering; Lombok-kwesties zijn oud-Lombok-vs-nieuwe-JDK/IDE-problemen — actuele versie via BOM + expliciete annotationProcessorPaths elimineert ze; zie §11 |
| Seed-data | Afgeleide JSON gecommit + `tools/seed-generator/`; producten uit Open Food Facts (ODbL, echte EAN's), recepten uit TheMealDB (free tier), bewaarregels hand-gecurateerd | Reproduceerbaar/offline; realistische barcode-demo; licentietekst + attribution in repo; generator documenteert herkomst |
| K8s-keten | Uitgesloten | Beslissing: focus op basis + eigen inbreng |
| **JWT-trust (fase 5)** | **Hybride gateway-model**: de gateway valideert RS256 + expiry één keer en injecteert de claims als headers (`X-User-Id`, `X-Household-Id`, `X-Role`) + `X-Gateway-Secret` (shared secret, zelfde kanaal als `X-Internal-Secret`). Services trusten de headers maar verifiëren de gateway via die secret-header; ze decoden het JWT zelf **niet** meer. Hardening: compose-poorten van services-only-internal houden (poort-mapping naar de host is een spoofing-bypass). | Één verifiatieplek; services licht en testbaar (headers zetten i.p.v. tokens signen); secret-header kost een aanvaller nog een secret. Bewust afweging: defense-in-depth (elke service verifieert zelf) offers voor simpliciteit — zie docs/handoff-next.md. Beslissing gebruiker, dec 2026. |

---

## 11. Dependencies & support-strategie

### 11.1 Vaste stack (keuzes en onderbouwing)

| Component | Versie | Onderbouwing |
|---|---|---|
| **Java** | **21 LTS** | LTS met de langste runway binnen het Spring 4.x-ecosysteem; Boot 4.1.x ondersteunt Java 17–26. Tempurin 21-jre als base-image. |
| **Spring Boot** | **4.1.x** (laatste patch) | OSS-support tot 31 jul 2027 — ruim na inlevering én demonstratie; bump naar 4.2.x blijft een parent-POM-change. 4.0.x (OSS-EOL 31 dec 2026) en 3.5.x (OSS-EOL jun 2026) zijn vermeden. |
| **Spring Cloud** | **2025.1 Oakwood** | De enige train die Boot 4.0/4.1 supported; Gateway, RateLimiter, CircuitBreaker inbegrepen. (2026.0 Paddington vereist Boot 4.2 en is pas 2 weken GA op peildatum — bewuste keuze voor stabiliteit.) |
| **Lombok** | **1.18.48** (via Boot 4.1-BOM) | Eerste versie met JDK 17–27 support; de bekende Lombok-fouten zijn compatibiliteitsproblemen tussen **oude** Lombok-versies en **nieuwe** JDK's/IDE's (bijv. `NoSuchFieldError: JCImport.qualid` op JDK 21, de ECJ/VS Code-jdtls 1.57-wave van okt-2026) — met de actuele versie + expliciete processor-paden een non-issue. |
| **Maven** | Maven-wrapper, 3.9.x | Reproduceerbaar; geen geïnstalleerde Maven nodig. |
| **Testcontainers** | Laatste 1.x via BOM | PostgreSQL, MySQL, MongoDB-modules. |
| **Caffeine** | Via Boot-BOM | In-process cache (§5.4). |

### 11.2 Docker-images (gepind, geen `latest`)

| Image | Tag | Reden |
|---|---|---|
| PostgreSQL | `postgres:18` | Nieuwe major; LTS-achtige cadence |
| MySQL | `mysql:8.4` | LTS-release |
| MongoDB | `mongo:8.0` | Stabiele 8.0-lijn |
| Base-image services | `eclipse-temurin:21-jre` | Volgt Temurin LTS-policy |
| Mailpit | `axllent/mailpit:<release-tag>` | Kleine tool; pinnen voor reproduceerbaarheid |

### 11.3 Upgrade-routines (hoe support langdurig gewaarborgd blijft)

1. **Centralisatie**: alle versies in `dependencyManagement` van de parent POM (Boot-parent + Cloud-BOM + Testcontainers-BOM). Één bump = alle 7 modules up-to-date. Dit is de belangrijkste upgrade-lever.
2. **Dependabot + OWASP dependency-check** in CI → deprecated/EOL-warnings automatisch; past in de agent-readiness-pillar "dependency update automation".
3. **`mvn versions:display-dependency-updates`** als gedocumenteerde review-routine (kwartaal).
4. **Support-beleid**: we tracken alleen Boot 4.1.x + Cloud 2025.1. Bij EOL (jul 2027) of bij een 4.2-LTS-migratie is de upgrade een parent-POM-bump; de release-train-compatibiliteit wordt per bump geverifieerd via de Spring support-mapping.
5. **Lombok-pinnen**: versie via BOM + `annotationProcessorPaths` expliciet in `maven-compiler-plugin` (default-compile én default-testCompile) — voorkomt de "annotation processor found nothing"-klassieke fouten op JDK 23+.

### 11.4 Afwijking t.o.v. het voorbeeld-POC

Het POC (`miverboven/apt-microservice-poc`) gebruikt Boot 3.1.3/3.1.4 + Cloud 2022.0.4 + Java 17 + `latest`-images — allemaal EOL/op non-reproduceerbaar. Wij kopiëren die keuzes niet; de spec is de bron van waarheid voor de eigen stack.

---

## 12. Seed-Data & Bronnen

### 12.1 Principe

Seeds komen uit **open databronnen**, maar worden **eenmalig afgeleid en gecommit** als JSON/SQL-bestand in de repo (geen netwerk-afhankelijkheid bij `docker compose up`). Het afleidings-script (`tools/seed-generator/`) documenteert de herkomst en maakt regeneratie mogelijk. Attribution conforms licenties in `docs/seed-attribution.md`.

### 12.2 Productcatalogus → Open Food Facts (ODbL/DbCL)

- **Bron**: Open Food Facts API v3 / advanced-search-export — 1,7M+ producten met **echte EAN-13 barcodes**, categorieën, allergenen, ingredienten.
- **Selectie**: ±80 gangbare EU/Belgische producten over ~12 categorieën (melk & zuivel, eieren, vlees, vis, groenten, fruit, pasta/graan, conserven, sauzen, kruiden, bakkerij, diepvries).
- **Afgeleid veld**: `ean13`, `name`, `category`, `description` uit OFF; **storageRules zijn hand-gecurateerd** (§12.4) — OFF heeft geen shelf-life-data en dat is bewust onze eigen domeinkennis.
- **Licentie**: ODbL — attribution + share-alike; credits in README + seed-attribution.md. Voor een schoolproject volstrekt binnen de licentie.
- **Barcode-realisme**: de app scant een échte EAN → `GET /catalog/products/{ean13}` matcht; onbekende EANs → fallback-formulier (handmatig product, `HOUSEHOLD`-scope).

### 12.3 Recepten → TheMealDB (free tier, dev/educational)

- **Bron**: TheMealDB API v1 (dev-key), 793 open recepten met naam, ingredienten + hoeveelheden, categorie/cuisine.
- **Selectie**: 20–30 recepten, bewust mix: vlees/vis/groente/vegetarisch/kids-vriendelijk, zónder zeldzame ingrediënten (maximaal benaderbaar met de 80 productseeds).
- **Mapping-knelpunt**: TheMealDB-ingredientnamen ("Chicken breast") → onze product-EAN's. Oplossing: hand-mapping-bestand `ingredient-name → ean13` in `tools/seed-generator/`; eindig (20–30 recepten × ±8 ingredienten) en zelf een waardevol repo-artefact.
- **Licentie**: free tier = development/educational use (schoolproject valt hieronder); attribution verplicht; geen app-store-publicatie (niet van toepassing).

### 12.4 Bewaarregels → hand-gecurateerde domeinkennis

- Tabel `productCategory → storageRules` (gedeeld over de 80 producten): shelf-life per `FRIDGE|FREEZER|PANTRY`, `forbiddenLocations`.
- Voorbeelden: vlees (koelkast 3 d, vriezer 180 d), eieren (**nooit vriezer**), zuivel (melk 5 d koelkast), pasta (droog 24 m), bladgroenten (koelkast 4 d), brood (koelkast 5 d / vriezer 90 d).
- Basis: gangbare consensus (verpakkingstips/FAVV-richtlijnen); bronnen in seed-attribution.md.

### 12.5 Overige seeds

| Dataset | Aanpak |
|---|---|
| Users/households/dependents | Handgemaakte demo-set in `tools/seed-generator/`: 2 households; co-ouderschap-geval expliciet (kind als `Dependent`, afwisselend aanwezig) |
| Voorraadsitems | Demo-script: items met `expiryDate` relatief t.o.v. vandaag → "expiring soon"-demo werkt altijd |
| Afvalhistoriek | Demo-script: ±20 discard-events verspreid over 3 maanden (voor zinvolle waste-stats) |
| Menus/lijsten | Niet geseed — worden live gegenereerd tijdens de demo (toont de AI-/rule-engines) |

### 12.6 Seed-flow

```
tools/seed-generator/
├── fetch-off.mjs          ← eenmalig: OFF API/advanced search → ruwe selectie
├── fetch-themealdb.mjs    ← eenmalig: TheMealDB → ruwe selectie
├── ingredient-mapping.json← handmatig: ingredient → ean13
├── storage-rules.json     ← handmatig: category → bewaarregels (§12.4)
└── generate.mjs           ← compileert alles naar:
    ├── inventory-service/.../seed/products.json      (±80, GLOBAL scope)
    ├── recipe-service/.../seed/recipes.json + ingredients (+ mapping-resolutie)
    └── auth-service/.../seed/demo-households.json
```

Elke service laadt zijn seed-JSON bij start (idempotent: bestaande entries overslaan). De ruwe fetch-scripts zijn optioneel en draaien nooit in compose.