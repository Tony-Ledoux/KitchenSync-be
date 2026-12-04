# Kitchen Companion — Projectspecificatie

## 1. Thema & Doel

**Kitchen Companion** is een multi-tenant voedselinventarissysteem waarmee huishoudens hun keukeninhoud bijhouden, voedselverspilling verminderen en maaltijden plannen.

### Kernfunctionaliteit
- Voedselinventaris bijhouden per huishouden met houdbaarheidsdatums
- Opslagregels afdwingen per voedseltype (koelkast / diepvries / droogkast)
- Automatische herberekening van vervaldatum bij wisselen van opslagplaats
- Weekmenu genereren op basis van beschikbare inventaris en receptbeoordelingen
- Boodschappenlijst genereren op basis van ontbrekende ingrediënten t.o.v. inventaris
- Multi-household ondersteuning met uitnodigingssysteem
- Globale catalogus beheerd door admin, uitbreidbaar per huishouden

### Optionele uitbreiding
- **AI receptgeneratie** via een OpenAI-compatibele cloud-API (OpenAI, Groq, Mistral) — enkel actief als een API-sleutel geconfigureerd is. Lokale AI-modellen (Ollama, LocalAI) zijn **niet geschikt** voor Raspberry Pi of minimale VM (zie §21 Resource constraints).

---

## 2. Architectuur

### 2.1 Overzicht

```
Flutter App
    │
    ▼
API Gateway (Spring Cloud Gateway)
    │  JWT-validatie, rate limiting, routing
    │  /admin/** → ADMIN-rol vereist
    │  /api/**   → USER-rol vereist
    │  /internal/** → niet publiek gerouteerd
    │
    ├──► auth-service      (PostgreSQL)
    ├──► inventory-service (MongoDB)
    ├──► recipe-service    (MongoDB)
    └──► menu-service      (PostgreSQL)

Intern (niet via gateway, X-Internal-Secret):
    auth / inventory / menu ──► notification-service (stateless) ──► SMTP (Mailpit in dev)
```

### 2.2 Microservices

| Service | Technologie | Database | Verantwoordelijkheid |
|---|---|---|---|
| **api-gateway** | Spring Cloud Gateway | — | Routing, JWT-filter, rate limiting |
| **auth-service** | Spring Boot | PostgreSQL | Registratie, login, JWT, huishoudens, invites, 2FA |
| **inventory-service** | Spring Boot | MongoDB | Voedselitems, opslagregels, catalogus |
| **recipe-service** | Spring Boot | MongoDB | Recepten, ingrediënten, beoordelingen |
| **menu-service** | Spring Boot | PostgreSQL | Weekmenu's, boodschappenlijsten |
| **notification-service** | Spring Boot | — (stateless) | Mails opmaken en versturen via SMTP |

### 2.3 Database-containers

Twee gedeelde database-containers met logisch gescheiden databases per service:

| Container | Interne databases |
|---|---|
| **postgres-container** (PostgreSQL) | `auth_db`, `menu_db` |
| **mongo-container** (MongoDB) | `inventory_db`, `recipe_db` |

Elke service praat enkel met zijn eigen database via aparte credentials. De isolatie is logisch (aparte database per service) in plaats van fysiek (aparte container per service), wat resource-gebruik beperkt bij lokale development en presentatie.

### 2.4 Monorepo-structuur

```
kitchen-companion/
│
├── README.md                        ← architectuuroverzicht, alle services, uitbreidingen
├── docker-compose.yml               ← alle services + databases opstarten
├── pom.xml                          ← parent POM (gedeelde Spring Boot versie, dependencies)
│
├── api-gateway/
│   ├── README.md                    ← L2 agent readiness documentatie
│   ├── pom.xml
│   ├── Dockerfile
│   └── src/
│
├── auth-service/
│   ├── README.md
│   ├── pom.xml
│   ├── Dockerfile
│   └── src/
│
├── inventory-service/
│   ├── README.md
│   ├── pom.xml
│   ├── Dockerfile
│   └── src/
│
├── recipe-service/
│   ├── README.md
│   ├── pom.xml
│   ├── Dockerfile
│   └── src/
│
├── menu-service/
│   ├── README.md
│   ├── pom.xml
│   ├── Dockerfile
│   └── src/
│
├── notification-service/
│   ├── README.md
│   ├── pom.xml
│   ├── Dockerfile
│   └── src/
│
├── docs/
│   ├── architecture.md              ← diagrammen en schemauitleg
│   ├── agentic-ai-usage.md         ← vereist door opdracht
│   └── openapi/                    ← OpenAPI specs per service (week 1)
│
└── .github/
    └── workflows/
        ├── auth-service.yml         ← triggert bij push naar auth-service/**
        ├── inventory-service.yml
        ├── recipe-service.yml
        ├── menu-service.yml
        ├── api-gateway.yml
        └── notification-service.yml
```

---

## 3. Domain-Driven Design

Elke service stemt overeen met een **Bounded Context**:

| Bounded Context | Service | Aggregate Roots |
|---|---|---|
| Identity & Household | auth-service | `User`, `Household`, `Invite` |
| Inventory | inventory-service | `InventoryItem`, `FoodType` |
| Recipe | recipe-service | `Recipe`, `Review` |
| Planning | menu-service | `WeekMenu`, `ShoppingList` |

### DDD-principes
- Elke service heeft **rijke domeinklassen** met eigen bedrijfslogica (bv. `InventoryItem.moveTo(storageType)` gooit zelf een `InvalidStorageTransferException`)
- **Value Objects** voor complexe waarden: `StorageRule`, `ExpiryDate`, `HouseholdRole`
- **Anti-Corruption Layer**: andere services kennen geen interne structuur van auth-service, enkel het resultaat van een lidmaatschapsvraag
- Geen anemic models — bedrijfslogica leeft in de domeinklassen, niet in de servicelaag

---

## 4. Household Isolatie

### Strategie: twee lagen

**Laag 1 — Gateway (authenticatie)**
- JWT valideren: geldig en niet verlopen?
- Voegt `X-User-Id` als header toe aan doorgestuurde requests
- Blokkeert ongeldige requests vóór ze een service bereiken

**Laag 2 — AuthService (autorisatie)**
- Elke service raadpleegt de AuthService intern voor lidmaatschapsvraag: *"is userId X lid van householdId Y?"*
- Interne endpoints (niet publiek via Gateway):
  - `GET /internal/households/{householdId}/members/{userId}`
  - `GET /internal/users/{userId}/households`
- Interne endpoints zijn enkel bereikbaar via Docker-intern netwerk
- Extra afscherming via vaste interne header `X-Internal-Secret` (waarde uit `.env`)

**Cache**: elke service houdt een korte in-memory cache (TTL: 5 min) van lidmaatschapsresultaten om herhaalde calls naar AuthService te vermijden.

### Flow

```
Flutter App
    │  JWT + request voor householdId B
    ▼
API Gateway
    │  ✅ JWT geldig? → doorsturen met X-User-Id header
    ▼
inventory-service
    │  Raadpleegt AuthService intern:
    │  "Is userId X lid van householdId B?"
    │  ❌ Nee → 403 Forbidden
    │  ✅ Ja → data teruggeven
```

---

## 5. Rollen & Rechten

### Globale applicatierollen (in JWT)

| Rol | Rechten |
|---|---|
| `USER` | Eigen huishoudens beheren, inventaris, recepten, menu |
| `ADMIN` | Globale catalogus beheren, items promoten naar globaal |

### Huishoud-rollen (in AuthService DB, niet in JWT)

| Rol | Rechten |
|---|---|
| `OWNER` | Huishouden beheren, leden uitnodigen, leden verwijderen |
| `MEMBER` | Inventaris, recepten en menu's gebruiken |

Een gebruiker kan in meerdere huishoudens zitten met verschillende rollen. Het JWT bevat de actief geselecteerde `householdId`.

---

## 6. Auth Service — Gedetailleerde Specificatie

### 6.1 Verantwoordelijkheden
- Registratie en login met JWT (access token + refresh token)
- Huishoudens aanmaken en beheren
- Huishoud-lidmaatschap valideren (intern endpoint)
- Invite-systeem met e-mail
- 2FA via TOTP (Google Authenticator-compatibel)
- Rollen: globale `ADMIN/USER` + huishoud `OWNER/MEMBER`

### 6.2 Datamodel (PostgreSQL)

**users**
| Veld | Type | Opmerking |
|---|---|---|
| `id` | UUID | Primary key |
| `email` | VARCHAR | Uniek |
| `passwordHash` | VARCHAR | bcrypt |
| `globalRole` | ENUM(`USER`, `ADMIN`) | |
| `twoFactorEnabled` | BOOLEAN | |
| `twoFactorSecret` | VARCHAR | Encrypted, TOTP secret |
| `twoFactorBackupCodes` | TEXT[] | 8 eenmalige codes |
| `createdAt` | TIMESTAMP | |

**households**
| Veld | Type | Opmerking |
|---|---|---|
| `id` | UUID | Primary key |
| `name` | VARCHAR | Bv. "Familie Janssen" |
| `createdAt` | TIMESTAMP | |

**household_members**
| Veld | Type | Opmerking |
|---|---|---|
| `userId` | UUID | FK → users |
| `householdId` | UUID | FK → households |
| `householdRole` | ENUM(`OWNER`, `MEMBER`) | |
| `joinedAt` | TIMESTAMP | |

**invites**
| Veld | Type | Opmerking |
|---|---|---|
| `id` | UUID | Primary key |
| `householdId` | UUID | FK → households |
| `invitedEmail` | VARCHAR | |
| `invitedByUserId` | UUID | FK → users |
| `role` | ENUM(`OWNER`, `MEMBER`) | Rol na acceptatie |
| `token` | VARCHAR | Unieke random string |
| `status` | ENUM(`PENDING`, `ACCEPTED`, `EXPIRED`, `REVOKED`) | |
| `expiresAt` | TIMESTAMP | +48u na aanmaak |

**household_profiles** *(leden zonder account — kinderen, vaste gasten)*
| Veld | Type | Opmerking |
|---|---|---|
| `id` | UUID | Primary key |
| `householdId` | UUID | FK → households |
| `name` | VARCHAR | Voornaam of bijnaam (bv. "Lena") |
| `type` | ENUM(`CHILD`, `GUEST`) | Uitbreidbaar |
| `birthYear` | INTEGER | Optioneel — voor leeftijdsgeschikte recepten |
| `presenceDefault` | ENUM(`ALWAYS`, `ALTERNATING`) | Standaard aanwezig of om de week |
| `presentOnEvenWeeks` | BOOLEAN | Alleen relevant bij `ALTERNATING` (ISO-weeknummer) |
| `createdByUserId` | UUID | FK → users |
| `createdAt` | TIMESTAMP | |

**profile_restrictions** *(allergieën, afkeurs, voorkeuren)*
| Veld | Type | Opmerking |
|---|---|---|
| `id` | UUID | Primary key |
| `profileId` | UUID | FK → household_profiles |
| `restrictionType` | ENUM(`ALLERGY`, `DISLIKE`, `PREFERENCE`) | |
| `value` | VARCHAR | FoodType-id of vrije tekst (bv. `chicken-raw`, `"broccolli"`) |

> **Logica:** `ALLERGY` is een harde filter — recepten met dat ingredient worden nooit voorgesteld als het profiel actief is. `DISLIKE` is een zachte negatieve score. `PREFERENCE` is een positieve score die de kans verhoogt dat het recept gekozen wordt.

### 6.3 Endpoints

| Methode | Pad | Auth | Beschrijving |
|---|---|---|---|
| `POST` | `/auth/register` | Publiek | Registreren |
| `POST` | `/auth/login` | Publiek | Inloggen, geeft JWT of pre-auth token bij 2FA |
| `POST` | `/auth/refresh` | Publiek | Access token vernieuwen |
| `GET` | `/auth/me` | USER | Eigen profiel |
| `POST` | `/auth/2fa/setup` | USER | 2FA inschakelen, geeft QR-code terug |
| `POST` | `/auth/2fa/verify` | Pre-auth token | 2FA-code verifiëren, geeft volledig JWT |
| `POST` | `/auth/2fa/disable` | USER | 2FA uitschakelen |
| `POST` | `/households` | USER | Nieuw huishouden aanmaken |
| `GET` | `/households` | USER | Eigen huishoudens ophalen |
| `GET` | `/households/{id}` | OWNER/MEMBER | Huishouddetails |
| `POST` | `/households/{id}/invites` | OWNER | Uitnodiging versturen |
| `GET` | `/households/{id}/invites` | OWNER | Openstaande invites bekijken |
| `DELETE` | `/households/{id}/invites/{inviteId}` | OWNER | Invite intrekken |
| `GET` | `/invites/{token}` | Publiek | Invite-info ophalen |
| `POST` | `/invites/{token}/accept` | USER | Invite accepteren |
| `DELETE` | `/households/{id}/members/{userId}` | OWNER | Lid verwijderen |
| `GET` | `/households/{id}/profiles` | OWNER/MEMBER | Profielen (kinderen/gasten) van huishouden |
| `POST` | `/households/{id}/profiles` | OWNER | Profiel aanmaken |
| `PUT` | `/households/{id}/profiles/{pid}` | OWNER | Profiel bijwerken (naam, geboortejaar, schema) |
| `DELETE` | `/households/{id}/profiles/{pid}` | OWNER | Profiel verwijderen |
| `GET` | `/households/{id}/profiles/{pid}/restrictions` | OWNER/MEMBER | Beperkingen ophalen |
| `POST` | `/households/{id}/profiles/{pid}/restrictions` | OWNER | Beperking toevoegen |
| `DELETE` | `/households/{id}/profiles/{pid}/restrictions/{rid}` | OWNER | Beperking verwijderen |
| `GET` | `/internal/households/{id}/members/{userId}` | Intern | Lidmaatschapscheck |
| `GET` | `/internal/users/{userId}/households` | Intern | Alle households van user |
| `GET` | `/internal/profiles` | Intern | Profielen ophalen op lijst van IDs (menu-service) |

### 6.4 Invite-flow

```
OWNER → POST /households/{id}/invites
    → AuthService maakt invite-record aan
    → Verstuurt e-mail met link: /invites/{token}/accept
    → Jan opent link in Flutter-app
    → Jan heeft account? → koppel direct
    → Jan heeft geen account? → redirect naar registratie, daarna koppelen
```

### 6.5 2FA-flow

**Inschakelen:**
```
POST /auth/2fa/setup
    → Genereert TOTP secret + QR-code
    → Gebruiker scant in Authenticator-app
    → Bevestigt met eerste 6-cijferige code
    → Secret wordt encrypted opgeslagen
    → 8 backup-codes worden teruggegeven (eenmalig!)
```

**Inloggen met 2FA:**
```
POST /auth/login (email + wachtwoord)
    → Credentials correct + 2FA actief
    → Geeft pre-auth token terug (geldig 5 min, geen volledige toegang)
POST /auth/2fa/verify (preAuthToken + code)
    → Code correct → geeft volledig JWT terug
    → Code fout → 401, pre-auth token blijft geldig
```

---

## 7. Inventory Service — Gedetailleerde Specificatie

### 7.1 Verantwoordelijkheden
- CRUD voor voedselitems per huishouden
- FoodType-catalogus (globaal + huishoud-specifiek)
- Opslagregels afdwingen (welke opslagplaatsen zijn toegestaan?)
- Automatische vervaldatumberekening op basis van opslagplaats
- Herberekening vervaldatum bij wisselen van opslagplaats
- Huishoud-specifieke overrides op globale opslagregels
- Bulk-import via CSV
- Barcode-lookup (nice to have)

### 7.2 Scope-mechanisme (catalogus)

Elk `FoodType` en elke `StorageRule` heeft een scope:

| Scope | Eigenaar | Zichtbaar voor |
|---|---|---|
| `GLOBAL` | Admin | Alle huishoudens |
| `HOUSEHOLD` | Huishouden | Enkel dat huishouden |

Bij queries: `scope = GLOBAL OR householdId = X`

**Promoten**: admin kloont een huishoud-item naar een nieuw globaal item. Het origineel blijft bij het huishouden.

**Override**: een huishouden kan een globale opslagregel lokaal overschrijven (bv. "vlees is bij ons 5 dagen goed in de koelkast"). De huishoud-override maskeert de globale regel bij queries.

### 7.3 Datamodel (MongoDB)

**food_types** collectie
```
{
  _id: UUID (string),
  name: "Rundvlees (rauw)",
  category: "Vlees",
  scope: "GLOBAL" | "HOUSEHOLD",
  householdId: null | UUID,
  createdBy: UUID,
  allowedStorageTypes: ["FRIDGE", "FREEZER"],
  storageRules: [
    {
      storageType: "FRIDGE",
      defaultExpiryDays: 3
    },
    {
      storageType: "FREEZER",
      defaultExpiryDays: 120
    }
  ]
}
```

**household_food_type_overrides** collectie
```
{
  _id: UUID,
  householdId: UUID,
  foodTypeId: UUID,
  storageType: "FRIDGE" | "FREEZER" | "PANTRY",
  customExpiryDays: 5
}
```

**inventory_items** collectie
```
{
  _id: UUID,
  householdId: UUID,
  foodTypeId: UUID,
  name: String,
  quantity: Number,
  unit: "gram" | "stuks" | "liter" | ...,
  currentStorageType: "FRIDGE" | "FREEZER" | "PANTRY",
  addedDate: Date,
  expirationDate: Date,
  storageHistory: [
    {
      from: "FRIDGE",
      to: "FREEZER",
      date: Date
    }
  ]
}
```

### 7.4 Opslaglogica

**Validatie bij aanmaken of verplaatsen:**
1. Is het nieuwe `storageType` in `allowedStorageTypes` van het `FoodType`? → anders `400 Bad Request`
2. Bereken nieuwe `expirationDate`: `datum van overzetten + expiryDays voor nieuw storageType`
3. Voeg entry toe aan `storageHistory`

**Scenario's:**
- `FRIDGE → FREEZER`: vervaldatum herberekend vanaf vandaag + diepvriesregel
- `FREEZER → FRIDGE`: vervaldatum herberekend vanaf vandaag + koelkastregel (korter!)
- Verboden wisseling (bv. eieren naar diepvries): `400 Bad Request` met uitleg

### 7.5 Bulk-import & Barcode

#### CSV Bulk-import
Gebruikers kunnen meerdere items in één keer importeren via een CSV-bestand. De inventory-service parsert de CSV, valideert elk item tegen de FoodType-catalogus en maakt de items aan. Rijen met fouten worden gerapporteerd in de response — de geldige rijen worden wél aangemaakt (geen alles-of-niets).

**CSV-formaat:**
```
name,foodTypeId,quantity,unit,storageType,expirationDate
Kipfilet,chicken-raw,500,gram,FRIDGE,2024-12-10
Volle melk,milk-full,2,liter,FRIDGE,
```

`expirationDate` is optioneel — bij afwezigheid wordt de vervaldatum automatisch berekend op basis van de opslagregel van het FoodType.

**Endpoint:**
```
POST /inventory/import/csv
Content-Type: multipart/form-data
```

**Response:** lijst van aangemaakte items + lijst van mislukte rijen met foutbeschrijving.

#### Barcode Scanning (nice to have)
Via de Flutter-camera scant de gebruiker een EAN/UPC barcode. De barcode-code wordt naar de backend gestuurd, die een externe productdatabank (bv. Open Food Facts — gratis, geen API-key vereist) raadpleegt en de productinformatie teruggeeft. De gebruiker bevestigt het gevonden product en voegt het toe aan de inventaris.

**Endpoint:**
```
GET /inventory/barcode/{code}
→ Zoekt product op in Open Food Facts
→ Returnt: naam, categorie, gesuggereerd FoodType
```

Dit endpoint doet een externe HTTP-call naar `https://world.openfoodfacts.org/api/v2/product/{code}`. Geen API-key nodig. Als het product niet gevonden wordt, geeft de Flutter-app de gebruiker de optie om het manueel in te voeren.

#### Foto van kasticket (nice to have)
De gebruiker fotografeert een kasticket in de Flutter-app. De foto gaat naar de backend, die de tekst herkent en omzet naar een **voorstel** van items. Er wordt niets automatisch opgeslagen: de gebruiker controleert en corrigeert de lijst in de app en bevestigt daarna (hergebruik van de CSV-importlogica).

Twee mogelijke aanpakken:

| Aanpak | Hoe | Voordeel | Nadeel |
|---|---|---|---|
| Vision-LLM | Foto naar een vision-model via de dynamische AI-provider (§8.3) | Hergebruikt bestaande provider-architectuur, begrijpt afkortingen | Vereist model met beeldondersteuning |
| OCR (Tesseract) | Tekst lokaal extraheren + eenvoudige parsing | Volledig lokaal, gratis | Afkortingen op tickets moeilijk te matchen |

**Endpoints:**
```
POST /inventory/import/receipt   (multipart, foto) → returnt lijst voorgestelde items (niet opgeslagen)
POST /inventory/import/confirm   (JSON, bevestigde items) → slaat items op
```

Prioriteit: laagst van alle features — enkel als week 5–6 tijd overlaat.

---

### 7.6 History Tracking

Elke wijziging aan een inventarisitem wordt bijgehouden in een aparte `inventory_events`-collectie. Dit vormt de basis voor het dashboard en de historiekweergave.

**inventory_events** collectie (MongoDB)
```
{
  _id: UUID,
  householdId: UUID,
  inventoryItemId: UUID,
  foodTypeId: UUID,
  foodTypeName: String,
  eventType: "ADDED" | "CONSUMED" | "EXPIRED" | "STORAGE_CHANGED" | "QUANTITY_UPDATED" | "DELETED",
  timestamp: Date,
  metadata: {
    quantityBefore: Number,
    quantityAfter: Number,
    unitBefore: String,
    storageBefore: String,
    storageAfter: String,
    expirationDate: Date
  }
}
```

Events worden automatisch aangemaakt bij elke bewerking:
- Item aanmaken → `ADDED`
- Item verwijderen → `DELETED`
- Storage wisselen → `STORAGE_CHANGED`
- Hoeveelheid wijzigen → `QUANTITY_UPDATED`
- Vervaldatum verstreken (gedetecteerd bij ophalen) → `EXPIRED`

### 7.7 Dashboard & Statistieken

Het dashboard biedt een overzicht van de huidige inventarisstatus en historische trends per huishouden.

**Huidige status (live queries):**

| Metric | Beschrijving |
|---|---|
| Totaal aantal items | Alle actieve inventarisitems van het huishouden |
| Vervallen items | Items waarvan `expirationDate` in het verleden ligt |
| Vervallen binnenkort | Items die binnen N dagen vervallen (configureerbaar, standaard 3 dagen) |
| Per opslagplaats | Aantal items per `FRIDGE / FREEZER / PANTRY` |
| Per categorie | Aantal items gegroepeerd op FoodType-categorie |

**Historiek (op basis van inventory_events):**

| Metric | Beschrijving |
|---|---|
| Verspilling per periode | Aantal/gewicht vervallen items per week/maand |
| Meest verspilde categorieën | Groepering van `EXPIRED`-events per FoodType-categorie |
| Toevoegingen vs. verbruik | `ADDED` vs. `CONSUMED` events over tijd (grafiek) |
| Opslagwisselingen | Overzicht van alle `STORAGE_CHANGED`-events |

### 7.8 Endpoints

| Methode | Pad | Auth | Beschrijving |
|---|---|---|---|
| `GET` | `/food-types` | USER | Globale + eigen HH food types |
| `POST` | `/food-types` | USER | Eigen HH food type aanmaken |
| `GET` | `/food-types/{id}` | USER | Detail van een food type |
| `GET` | `/inventory` | USER | Inventaris van actief huishouden |
| `POST` | `/inventory` | USER | Item toevoegen aan inventaris |
| `PATCH` | `/inventory/{id}` | USER | Item bijwerken (ook storage wisselen) |
| `DELETE` | `/inventory/{id}` | USER | Item verwijderen |
| `GET` | `/inventory/expiring` | USER | Items die binnenkort vervallen (standaard 3 dagen) |
| `GET` | `/inventory/expired` | USER | Items die reeds vervallen zijn |
| `POST` | `/inventory/import/csv` | USER | Bulk-import via CSV-bestand |
| `GET` | `/inventory/barcode/{code}` | USER | Barcode-lookup via Open Food Facts (nice to have) |
| `GET` | `/dashboard/summary` | USER | Live overzicht: totalen, vervallen, per opslagplaats |
| `GET` | `/dashboard/history` | USER | Historiek van events (pagineerbaar, filterbaar op periode) |
| `GET` | `/dashboard/waste` | USER | Verspillingsrapport per periode en categorie |
| `GET` | `/dashboard/trends` | USER | Toevoegingen vs. verbruik over tijd |
| `POST` | `/admin/food-types` | ADMIN | Globaal food type aanmaken |
| `PATCH` | `/admin/food-types/{id}` | ADMIN | Globaal food type bijwerken |
| `POST` | `/admin/food-types/{id}/promote` | ADMIN | HH-item klonen naar globaal |

---

## 8. Recipe Service — Gedetailleerde Specificatie

### 8.1 Verantwoordelijkheden
- CRUD voor recepten (globaal + huishoud-specifiek)
- Ingrediëntenlijst per recept (gekoppeld aan FoodType-IDs)
- Beoordelingen (reviews) per recept

### 8.2 Datamodel (MongoDB)

**recipes** collectie
```
{
  _id: UUID,
  name: "Spaghetti Bolognese",
  scope: "GLOBAL" | "HOUSEHOLD",
  householdId: null | UUID,
  createdBy: UUID,
  description: String,
  preparationTimeMinutes: Number,
  servings: Number,
  ingredients: [
    {
      foodTypeId: UUID,
      name: String,
      quantity: Number,
      unit: String
    }
  ],
  averageRating: Number,
  reviewCount: Number
}
```

**reviews** collectie
```
{
  _id: UUID,
  recipeId: UUID,
  householdId: UUID,
  userId: UUID,
  rating: Number (1–5),
  comment: String,
  createdAt: Date
}
```

### 8.3 AI Receptgeneratie (Dynamische Provider) ⚠️ Optioneel

> **Dit onderdeel is volledig optioneel.** De recipe-service werkt zonder AI-configuratie: recepten worden dan enkel handmatig aangemaakt en opgehaald. Het AI-endpoint geeft `503 Service Unavailable` terug zolang er geen geldige provider geconfigureerd is. Er is geen fallback naar een lokaal model.

Het AI-endpoint is **provider-agnostisch** via het **Strategy Pattern**: de recipe-service kent een abstracte `LlmProvider`-interface met meerdere concrete implementaties. Welke provider gebruikt wordt, is instelbaar per huishouden (override) of globaal via admin-configuratie — zonder herstart van de service.

#### Provider-architectuur

```
LlmProvider (interface)
    ├── OpenAiProvider       → OpenAI API, Groq, Mistral, Together.ai, ...
    │                           (alles met een OpenAI-compatibele REST API)
    ├── OllamaProvider       → lokale modellen via Ollama (Llama 3, Mistral, Gemma, ...)
    └── CustomProvider       → eigen endpoint met OpenAI-compatibel formaat
```

Elke provider heeft dezelfde interface: krijgt een `LlmRequest` binnen (prompt + parameters), geeft een `LlmResponse` terug (gegenereerde tekst). De recipe-service weet niet welke provider actief is — enkel de `ProviderFactory` weet dat op basis van de geconfigureerde `providerId`.

#### Provider-configuratie datamodel (MongoDB, recipe-service)

**ai_provider_configs** collectie
```
{
  _id: UUID,
  scope: "GLOBAL" | "HOUSEHOLD",
  householdId: null | UUID,
  providerType: "OPENAI_COMPATIBLE",
  displayName: "Lokale Llama 3",
  config: {
    baseUrl: "http://ollama:11434",   ← voor Ollama / custom
    apiKey: "sk-...",                 ← voor OpenAI-compatibel (encrypted)
    modelName: "llama3.2",
    maxTokens: 1500,
    temperature: 0.7
  },
  isDefault: true,
  createdBy: UUID
}
```

Prioriteit bij selectie: huishoud-specifieke config → globale standaard-config → geen provider geconfigureerd = `503 Service Unavailable` (geen lokale fallback).

#### Ondersteunde providers

| Provider | Vereiste config | Opmerking |
|---|---|---|
| OpenAI | `apiKey`, `modelName` (bv. `gpt-4o-mini`) | Cloud |
| Groq | `apiKey`, `baseUrl: api.groq.com`, `modelName` | Cloud, snel |
| Mistral | `apiKey`, `baseUrl: api.mistral.ai`, `modelName` | Cloud |
| Docker Model Runner | `baseUrl: http://model-runner.docker.internal:12434/engines/llama.cpp/v1`, `modelName` | Enkel voor lokale dev op Docker Desktop — niet voor Pi/VM |
| Ollama | `baseUrl: http://ollama:11434`, `modelName` (bv. `llama3.2`) | Enkel voor lokale dev — niet voor Pi/VM |
| LocalAI | `baseUrl: http://localai:8080`, `modelName` | Enkel voor lokale dev — niet voor Pi/VM |
| Eigen server | `baseUrl`, optioneel `apiKey`, `modelName` | Elk OpenAI-compatibel endpoint |

Alle providers zijn van het type `OPENAI_COMPATIBLE` — er is slechts één provider-implementatie nodig. De `baseUrl` en optionele `apiKey` zijn het enige verschil.

> ⚠️ **Lokale modellen zijn ongeschikt voor Raspberry Pi of minimale cloud-VM.** Een klein model zoals Llama 3.2 3B vereist al 4–6 GB RAM puur voor de inferentie, bovenop het RAM-gebruik van de andere services. Op een Pi of VM met 4 GB is dat onmogelijk. Cloud-providers (OpenAI, Groq, Mistral) werken wel — het zijn gewone HTTPS-calls van de recipe-service, die geen extra RAM kosten. Lokale modellen zijn enkel bruikbaar op de **ontwikkelingscomputer** via Docker Desktop.

#### Generatie-flow

```
POST /recipes/generate
    │  Body: { preferences?, cuisine?, servings?, maxMinutes?, providerId? }
    │         providerId is optioneel — anders wordt de standaard gebruikt
    ▼
recipe-service
    │  1. Haal inventaris op via inventory-service (intern)
    │  2. Prioritiseer items die ≤ 2 dagen vervallen
    │  3. Bepaal actieve provider (household override → global default)
    │  4. Bouw gestructureerde prompt op
    │  5. Stuur naar provider via LlmProvider.generate()
    │  6. Parseer JSON-respons → Recipe-object
    │  7. Match ingrediënten aan FoodType-IDs waar mogelijk
    ▼
Response: gegenereerd recept (nog niet opgeslagen)
    │  Gebruiker bevestigt → POST /recipes
    │  Gebruiker verwerpt → niets opgeslagen
```

#### Prompt-strategie

De service stuurt een **gestructureerde JSON-prompt** naar de LLM met expliciete instructies om terug te antwoorden als JSON (conform het `Recipe`-schema). Dit maakt het parsen deterministisch en onafhankelijk van de taal of schrijfstijl van het model.

Slimme prioritisering: items die binnen 2 dagen vervallen krijgen hogere prioriteit in de prompt — zo helpt de AI actief voedselverspilling te verminderen.

#### Endpoints voor provider-beheer

| Methode | Pad | Auth | Beschrijving |
|---|---|---|---|
| `GET` | `/ai/providers` | USER | Beschikbare providers voor het huishouden |
| `GET` | `/ai/providers/active` | USER | Huidige actieve provider |
| `POST` | `/ai/providers` | OWNER | Eigen provider-config aanmaken (HH-scope) |
| `PATCH` | `/ai/providers/{id}` | OWNER | Provider-config bijwerken |
| `DELETE` | `/ai/providers/{id}` | OWNER | Provider-config verwijderen |
| `POST` | `/admin/ai/providers` | ADMIN | Globale provider-config aanmaken |
| `PATCH` | `/admin/ai/providers/{id}/default` | ADMIN | Globale standaard instellen |

### 8.4 Endpoints

| Methode | Pad | Auth | Beschrijving |
|---|---|---|---|
| `GET` | `/recipes` | USER | Globale + eigen HH recepten |
| `POST` | `/recipes` | USER | Eigen HH recept aanmaken |
| `GET` | `/recipes/{id}` | USER | Receptdetail |
| `PATCH` | `/recipes/{id}` | USER/ADMIN | Recept bijwerken |
| `DELETE` | `/recipes/{id}` | USER/ADMIN | Recept verwijderen |
| `POST` | `/recipes/{id}/reviews` | USER | Beoordeling toevoegen |
| `GET` | `/recipes/{id}/reviews` | USER | Beoordelingen ophalen |
| `POST` | `/recipes/generate` | USER | AI-gegenereerd recept op basis van inventaris *(geeft 503 terug als geen provider geconfigureerd)* |
| `POST` | `/admin/recipes` | ADMIN | Globaal recept aanmaken |
| `POST` | `/admin/recipes/{id}/promote` | ADMIN | HH-recept klonen naar globaal |

---

## 9. Menu Service — Gedetailleerde Specificatie

### 9.1 Verantwoordelijkheden
- Weekmenu genereren op basis van inventaris + receptbeoordelingen + actieve profielen (kinderen, gasten)
- Boodschappenlijst genereren (ontbrekende ingrediënten t.o.v. inventaris)
- Cross-service communicatie: raadpleegt recipe-service, inventory-service en auth-service via Gateway

### 9.2 Generatie-algoritme (weekmenu)

De gebruiker geeft bij het genereren optioneel mee **welke profielen actief zijn** die week (bv. kind Lena is er van maandag t/m woensdag). De menu-service haalt die profielen op bij auth-service en past het algoritme aan.

**Stappen:**
1. Haal beschikbare inventaris op voor het huishouden (via inventory-service)
2. Haal actieve profielen op (via `GET /internal/profiles?ids=...` op auth-service); als geen profielen meegegeven, gebruik enkel scores van accountgebruikers
3. **Compileer beperkingen vanuit alle actieve profielen:**
   - `ALLERGY` → harde uitsluitingslijst (unie van alle actieve profielen)
   - `DISLIKE` → negatieve wegingsfactor op score
   - `PREFERENCE` → positieve wegingsfactor op score
4. Haal recepten op gesorteerd op gemiddelde beoordeling (via recipe-service), **filter eerst op harde uitsluitingen**
5. Rank resterende recepten op:
   - Overlap van ingrediënten met beschikbare inventaris
   - Positieve/negatieve gewichten van actieve profielen
   - Variatie in categorie (één soep, één pasta, enz.)
6. Selecteer 7 recepten (één per dag)
7. Sla weekmenu op inclusief de profielen die actief waren bij generatie

**Co-ouderschap-scenario:**
- Kind Lena is er enkel week 2 (ISO even weken). In haar profiel staat `presenceDefault = ALTERNATING`, `presentOnEvenWeeks = true`.
- De Flutter-app toont bij het genereren automatisch de suggestie "Lena is er deze week" of "Lena is er niet" op basis van het ISO-weeknummer.
- De gebruiker kan dit altijd manueel overschrijven vóór het genereren.
- De API accepteert altijd een expliciete lijst `activeProfileIds` — de app-logica bepaalt de suggestie, de backend vertrouwt op wat de gebruiker instuurt.

### 9.3 Datamodel (PostgreSQL)

**week_menus**
| Veld | Type | Opmerking |
|---|---|---|
| `id` | UUID | |
| `householdId` | UUID | |
| `weekStartDate` | DATE | Maandag van de week |
| `generatedAt` | TIMESTAMP | |

**week_menu_days**
| Veld | Type | Opmerking |
|---|---|---|
| `id` | UUID | |
| `weekMenuId` | UUID | FK → week_menus |
| `dayOfWeek` | ENUM(`MON`..`SUN`) | |
| `recipeId` | UUID | Referentie naar recipe-service |

**shopping_lists** *(één actieve gedeelde lijst per huishouden)*
| Veld | Type | Opmerking |
|---|---|---|
| `id` | UUID | |
| `householdId` | UUID | |
| `weekMenuId` | UUID | Optioneel — lijst kan ook los van een weekmenu bestaan |
| `status` | ENUM(`ACTIVE`, `COMPLETED`) | Max. één `ACTIVE` lijst per huishouden |
| `version` | BIGINT | Verhoogt bij elke wijziging aan de lijst of een item (sync-teller) |
| `createdAt` | TIMESTAMP | |
| `completedAt` | TIMESTAMP | Wanneer de boodschappen afgerond zijn |

**shopping_list_items**
| Veld | Type | Opmerking |
|---|---|---|
| `id` | UUID | Door de **app** aangemaakt (UUID v4) → offline toevoegen zonder dubbels |
| `shoppingListId` | UUID | FK → shopping_lists |
| `foodTypeId` | VARCHAR | Optioneel — natural key uit inventory-service (bv. `chicken-raw`); leeg bij vrije tekst |
| `name` | VARCHAR | Bv. "Melk" of vrije tekst "Verjaardagskaars" |
| `quantity` | DECIMAL | |
| `unit` | VARCHAR | |
| `source` | ENUM(`MENU`, `MANUAL`) | Gegenereerd uit weekmenu of handmatig toegevoegd |
| `checked` | BOOLEAN | |
| `checkedByUserId` | UUID | Wie het item afvinkte → app toont "✓ door Jan" |
| `checkedAt` | TIMESTAMP | |
| `updatedAt` | TIMESTAMP | Voor conflictafhandeling |
| `updatedInVersion` | BIGINT | Lijstversie waarin dit item laatst wijzigde (voor delta-sync) |
| `deleted` | BOOLEAN | Soft delete, zodat andere toestellen de verwijdering ook zien |

### 9.4 Gedeelde boodschappenlijst — samenwerken in de winkel

**Doel:** meerdere huishoudleden werken tegelijk aan dezelfde lijst. Wat de één afvinkt, ziet de ander binnen enkele seconden, zodat niets dubbel gekocht wordt.

**Kernregels**
1. **Eén actieve lijst per huishouden.** Een weekmenu genereren *voegt* ontbrekende ingrediënten toe aan de actieve lijst (en telt hoeveelheden op bij hetzelfde `foodTypeId`) in plaats van een nieuwe lijst te maken.
2. **Afvinken is een expliciete toestand, geen toggle.** De app stuurt `checked: true` of `checked: false`, nooit "wissel om". Als twee mensen hetzelfde item tegelijk afvinken, is het resultaat gewoon "afgevinkt" — geen fout en geen omgekeerd resultaat.
3. **Laatste schrijver wint per item** (op basis van `updatedAt`). Bij een boodschappenlijst is dat genoeg; een uitgebreid merge-mechanisme is niet nodig.
4. **Wie vinkte af?** `checkedByUserId` wordt getoond ("✓ Jan, 2 min geleden"), zodat je ziet dat iemand anders het al in zijn kar heeft.

**Synchronisatie: Server-Sent Events (SSE)**

Marie's Flutter-app opent één lange HTTP-verbinding naar de gateway zodra het lijstscherm opent:
```
GET /menu/shopping-list/active/stream
Authorization: Bearer <JWT>
Accept: text/event-stream
```
De gateway stuurt dit door naar `menu-service`. De verbinding blijft open; de server stuurt events zodra iemand de lijst wijzigt:

```
event: ITEM_CHECKED
data: {"itemId":"…","checked":true,"checkedBy":"Jan","checkedAt":"2025-01-08T10:23:00Z"}

event: ITEM_ADDED
data: {"itemId":"…","name":"Verjaardagskaars","quantity":1,"unit":"stuk","source":"MANUAL"}

event: ITEM_DELETED
data: {"itemId":"…"}

event: LIST_COMPLETED
data: {"shoppingListId":"…"}
```

**Stroom bij één afvinktik:**
1. Jan stuurt `PATCH /menu/shopping-list/{id}/items/{itemId}` → `{ "checked": true }`
2. `menu-service` slaat op in DB en publiceert intern een `ITEM_CHECKED`-event op de SSE-stream van dat huishouden
3. Marie's open stream-verbinding ontvangt het event direct — geen polling, geen extra request

**SSE via Spring Cloud Gateway:** Spring Cloud Gateway ondersteunt reactieve lange verbindingen (SSE) natively via WebFlux. De JWT-filter werkt identiek aan gewone REST-calls. Geen extra configuratie nodig voor de gateway.

**Reconnect bij verbindingsverlies (slecht bereik in de winkel):**
- De Flutter SSE-client herverbindt automatisch met `Last-Event-ID`-header (browser-standaard, ook beschikbaar in Flutter SSE-libraries)
- De server stuurt bij reconnect alle events die gemist werden op basis van de meegestuurde `version` (of de volledige huidige lijst als fallback)
- Afvinkacties die offline werden gedaan, zitten in de wachtrij en worden via `POST .../items/batch` gestuurd bij herverbinding

**Offline in de winkel (Flutter-side)**
- De app bewaart de lijst lokaal en zet afvinkacties in een wachtrij als er geen verbinding is.
- Bij herverbinding stuurt de app de wachtrij in één batch (`POST .../items/batch`). Omdat item-ID's door de app worden aangemaakt en afvinken een expliciete toestand is, kan een batch veilig opnieuw verstuurd worden (idempotent).

**Boodschappen afronden → inventaris**
- `POST /menu/shopping-list/{id}/complete` zet de lijst op `COMPLETED`. De afgevinkte items met een `foodTypeId` worden als voorstel teruggegeven, zodat de app ze in één keer aan de inventaris kan toevoegen (via de bestaande inventory-endpoints). Niet-afgevinkte items schuiven door naar een nieuwe actieve lijst.

### 9.5 Endpoints

| Methode | Pad | Auth | Beschrijving |
|---|---|---|---|
| `GET` | `/menu/week` | USER | Huidig weekmenu van actief HH |
| `POST` | `/menu/week/generate` | USER | Nieuw weekmenu genereren (body: `{ activeProfileIds?: UUID[] }`) |
| `PATCH` | `/menu/week/{id}/day/{day}` | USER | Recept van dag aanpassen |
| `POST` | `/menu/week/{id}/shopping-list` | USER | Ontbrekende ingrediënten van weekmenu toevoegen aan actieve lijst |
| `GET` | `/menu/shopping-list/active` | USER | Actieve lijst ophalen (volledige snapshot bij app-start) |
| `GET` | `/menu/shopping-list/active/stream` | USER | SSE-stream: live events (`ITEM_CHECKED`, `ITEM_ADDED`, `ITEM_DELETED`, `LIST_COMPLETED`) |
| `POST` | `/menu/shopping-list/active/items` | USER | Item handmatig toevoegen (ID door app gegenereerd) |
| `PATCH` | `/menu/shopping-list/{id}/items/{itemId}` | USER | Item bijwerken / afvinken (`{ checked: true }`, hoeveelheid) |
| `DELETE` | `/menu/shopping-list/{id}/items/{itemId}` | USER | Item verwijderen (soft delete) |
| `POST` | `/menu/shopping-list/{id}/items/batch` | USER | Offline-wachtrij in één keer synchroniseren |
| `POST` | `/menu/shopping-list/{id}/complete` | USER | Boodschappen afronden, voorstel voor inventaris |

---

## 10. Notification Service — Gedetailleerde Specificatie

### 10.1 Verantwoordelijkheden
- Interne e-mails opmaken en versturen op verzoek van andere services
- Geen eigen publieke API — alleen bereikbaar via intern netwerk (geen routing via gateway)
- Stateless: geen eigen database; templates zitten als bestanden in de service

### 10.2 Mail-templates (Thymeleaf HTML)

| Template-id | Wanneer | Verstuurd door |
|---|---|---|
| `invite` | Invite verstuurd naar nieuw lid | auth-service |
| `invite-accepted` | Lid heeft invite aanvaard | auth-service |
| `expiry-warning` | Item vervalt binnen 24u | inventory-service (geplande job) |
| `weekly-menu` | Weekmenu gegenereerd (optioneel) | menu-service |

### 10.3 Intern endpoint

```
POST /internal/notifications/email
Header: X-Internal-Secret: <gedeeld geheim uit .env>
Body:
{
  "to": "jan@example.com",
  "templateId": "invite",
  "variables": {
    "recipientName": "Jan",
    "householdName": "Familie Janssen",
    "inviteLink": "https://app.example.com/invites/abc123"
  }
}
```

De service lost het `templateId` op naar een Thymeleaf-template, vult de variabelen in en verstuurt de mail via JavaMailSender → SMTP. Mailpit vangt alles op in development (root `.env`: `MAIL_HOST=mailpit`, `MAIL_PORT=1025`).

### 10.4 Foutafhandeling

Als het SMTP-verzoek mislukt (Mailpit niet bereikbaar, networkfout), logt de service een fout en geeft een `502` terug. De aanroepende service beslist of hij het opnieuw probeert — de notification-service zelf doet géén retry-logica (houdt de service simpel).

---

## 11. API Gateway — Gedetailleerde Specificatie

### 11.1 Verantwoordelijkheden
- JWT-validatie (filter op alle beveiligde routes)
- Routing naar de correcte microservice
- Rate limiting
- Doorsturen van `X-User-Id` als header naar interne services
- `/admin/**` routes enkel toegankelijk voor `ADMIN`-rol
- `/internal/**` routes nooit publiek gerouteerd

### 11.2 Rate Limiting
- Implementatie via `RequestRateLimiter` filter in Spring Cloud Gateway
- Per gebruiker (op basis van `X-User-Id` of IP bij niet-ingelogde routes)
- Configuratie: maximaal N requests per minuut (te bepalen)
- Response bij overschrijding: `429 Too Many Requests`

### 11.3 Routing-overzicht

| Extern pad | Intern doelservice | Authenticatie |
|---|---|---|
| `/api/auth/**` | auth-service | Publiek (register, login) of USER |
| `/api/inventory/**` | inventory-service | USER |
| `/api/recipes/**` | recipe-service | USER |
| `/api/menu/**` | menu-service | USER |
| `/admin/inventory/**` | inventory-service | ADMIN |
| `/admin/recipes/**` | recipe-service | ADMIN |
| `/internal/**` | — | Nooit gerouteerd |

---

## 12. ID-strategie

| Context | ID-type | Reden |
|---|---|---|
| Alle entiteiten (users, items, recepten, ...) | **UUID v4** | Wereldwijd uniek, niet voorspelbaar, native Spring Boot/JPA/MongoDB support |
| FoodType catalogus-sleutels | **Natural Key** (bv. `chicken-raw`) | Stabiele seed-data, leesbaar in bedrijfslogica |

Cross-service referenties bevatten enkel de UUID van het gerefereerde item — nooit de volledige data van een andere service.

---

## 13. Monitoring

### Prometheus
- Spring Boot Actuator + Micrometer toegevoegd aan elke service
- Metrics exposed op `/actuator/prometheus` per service
- Centrale `prometheus.yml` scrapt alle services

### Grafana
- Dashboards per service: request rates, latency, foutpercentages
- Vervangt de standaard Prometheus Expression Browser

### Docker Compose services (monitoring)
- `prometheus`-container
- `grafana`-container

---

## 14. Notificaties & E-mail

### E-mail (backend)
Alle e-mails lopen via de **notification-service** (§10): auth-service, inventory-service en menu-service roepen het interne endpoint aan, enkel de notification-service praat met SMTP. Voor lokale ontwikkeling en testen wordt **Mailpit** gebruikt als SMTP-opvangnet — alle verstuurde mails zijn zichtbaar via een webinterface op poort 8025, zonder dat er echte mails verstuurd worden.

Mailpit draait als extra container in de `docker-compose.yml`. De SMTP-configuratie wordt via een **root-level `.env`-bestand** (in de monorepo-hoofdmap) ingesteld; enkel de notification-service gebruikt de SMTP-variabelen:

```
# .env (root van de monorepo)
MAIL_HOST=mailpit
MAIL_PORT=1025
MAIL_FROM=noreply@kitchen-companion.local
```

De notification-service krijgt deze variabelen via Docker Compose `env_file`. In productie worden deze waarden vervangen door echte SMTP-credentials (bv. SendGrid, Mailgun) — de applicatiecode verandert niet.

### Real-time notificaties (Flutter-side)
Vervaldatumwaarschuwingen ("item vervalt morgen") worden **client-side** afgehandeld in de Flutter-app via polling op de bestaande `/inventory/expiring`-endpoint. Geen WebSockets of server-side push-mechanisme nodig — de Flutter-app pollt bij het openen van de app of op een achtergrond-timer en toont een lokale notificatie via het Flutter-notificatiesysteem.

Dit houdt de backend eenvoudig en vermijdt extra infrastructuur (geen Redis Pub/Sub, geen SSE-endpoint).

---

## 15. Deployment

### Docker
- Elke service heeft een eigen `Dockerfile`
- `docker-compose.yml` in de root start alle services, databases, monitoring en Mailpit
- Root-level `.env`-bestand voor gedeelde configuratie (SMTP, DB-credentials, JWT-secret, interne secret)
- Optionele `--profile local-ai` voor Ollama (lokaal LLM-model)

### GitHub Actions
- Eén workflow per service, triggert bij push naar de betreffende submap
- Stappen: build → test → Docker image bouwen → pushen naar registry
- Reusable workflow template voor alle services (enkel servicenaam als variabele)

---

## 16. Uitbreidingen (schoolopdracht)

| Uitbreiding | Implementatie | Punt |
|---|---|---|
| Eigen Auth service | auth-service met JWT + refresh tokens | +25% |
| Rate limiting op Gateway | Spring Cloud Gateway RequestRateLimiter | +5% |
| Prometheus | Spring Actuator + Micrometer + prometheus container | +20% |
| Grafana | Grafana container + dashboards | +15% |

**Totaal: 70% (basis) + 65% (uitbreidingen) = 135% mogelijk**

---

## 17. L2 Agent Readiness

Vereist op alle repositories (submappen in monorepo):

| Pillar | Implementatie |
|---|---|
| Style & Linting | Checkstyle of Spotless Maven plugin |
| Testing | JUnit 5, minstens 1 test per servicelaag |
| Documentation | README.md per service met endpoints, omgevingsvariabelen, hoe te runnen |
| Dev Environment | `pom.xml`, `Dockerfile`, `docker-compose.yml` |
| CI/CD | GitHub Actions per service |
| Security | `.gitignore` sluit `.env` en `secrets.properties` uit |

CLI-verificatie: `npx @kodus/agent-readiness ./auth-service` (per submap uitvoeren)

---

## 18. Tijdlijn

| Week | Periode | Focus |
|---|---|---|
| **1** | 4–10 dec | OpenAPI specs schrijven, monorepo setup, DB-schema's op papier, Docker Compose basisbestand, seed-data FoodTypes plannen |
| **2** | 11–17 dec | auth-service (registratie, login, JWT, households, invites, 2FA, rollen), API Gateway (routing, JWT-filter, rate limiting) |
| **3** | 18–24 dec | inventory-service (FoodTypes + opslagregels + seed-data, CRUD items, validatie, vervaldatumberekening, **history events**), recipe-service (CRUD recepten + reviews), **notification-service** (templates + intern endpoint, invite-mails van auth-service omzetten) |
| **4** | 25–31 dec | inventory-service **dashboard-endpoints** (summary, history, waste, trends), menu-service (weekmenu genereren, boodschappenlijst), cross-service integratie testen |
| **5** | 1–7 jan | Prometheus + Grafana opzetten, unit tests, integration tests, GitHub Actions finaliseren; **AI receptgeneratie optioneel** (alleen starten als weken 2–4 op schema zijn en er een cloud API-sleutel beschikbaar is) |
| **6** | 8–15 jan | README's afwerken (L2+), agentic-ai-usage.md schrijven, Flutter koppelen (incl. dashboard-schermen), presentatievoorbereiding |

### Kritiek pad
Auth-service (week 2) is het zwaarste onderdeel. Als dit uitloopt, schuift alles. Begin hier op dag 1 mee.

---

## 19. API-First & Left-Shift Strategie

1. **OpenAPI specs schrijven vóór code** (week 1) → Spring Boot implementeert gegenereerde interfaces, Flutter genereert client-code automatisch
2. **Mock-server** (Mockoon of Prism) op basis van de spec → Flutter-ontwikkeling start parallel, onafhankelijk van backend-voortgang
3. **TDD voor bedrijfslogica** — opslagregels en vervaldatumberekening eerst testen, dan implementeren
4. **Gedeelde OpenAPI spec als contract** tussen services — wijziging in recipe-service API wordt onmiddellijk zichtbaar voor menu-service

---

## 20. Technologiestack

| Component | Technologie |
|---|---|
| Backend services | Java 21, Spring Boot 3.x |
| API Gateway | Spring Cloud Gateway |
| SQL database | PostgreSQL |
| NoSQL database | MongoDB |
| ORM (SQL) | Spring Data JPA + Hibernate |
| ORM (NoSQL) | Spring Data MongoDB |
| Auth | JWT (access + refresh token), TOTP (2FA) |
| AI receptgeneratie *(optioneel)* | OpenAI-compatibele cloud-API (OpenAI, Groq, Mistral) — enkel actief als API-sleutel aanwezig; lokale modellen enkel op dev-machine |
| Testing | JUnit 5, Mockito, Testcontainers |
| Monitoring | Prometheus, Grafana, Micrometer |
| Containerisatie | Docker, Docker Compose |
| CI/CD | GitHub Actions |
| Linting | Checkstyle of Spotless |
| Mobile | Flutter |
| API-spec | OpenAPI 3.0 (YAML) |
to, Testcontainers |
| Monitoring | Prometheus, Grafana, Micrometer |
| Containerisatie | Docker, Docker Compose |
| CI/CD | GitHub Actions |
| Linting | Checkstyle of Spotless |
| Mobile | Flutter |
| API-spec | OpenAPI 3.0 (YAML) |
sche cloud-VM**. Dat legt harde grenzen op aan geheugen, CPU en CPU-architectuur. Deze sectie beschrijft hoe het ontwerp daarmee omgaat.

> ⚠️ Alle geheugencijfers hieronder zijn **ruwe schattingen**. Meet het werkelijke verbruik in week 5 met `docker stats` en de Grafana-dashboards, en stel de limieten daarna bij.

### 21.1 Geschat geheugenbudget

| Component | Aantal | Geschat RAM per stuk (MB) | Totaal (MB) |
|---|---:|---:|---:|
| Spring Boot services (getuned) | 6 | 200–300 | 1.200–1.800 |
| API Gateway (getuned) | 1 | 200–300 | 200–300 |
| PostgreSQL | 1 | 100–200 | 100–200 |
| MongoDB | 1 | 200–400 | 200–400 |
| Prometheus *(profiel `monitoring`)* | 1 | 100–200 | 100–200 |
| Grafana *(profiel `monitoring`)* | 1 | 80–150 | 80–150 |
| Mailpit *(profiel `dev`)* | 1 | 20–50 | 20–50 |
| OS + Docker | — | — | 300–500 |
| **Totaal** | | | **≈ 2,2 – 3,6 GB** |

Conclusie: **4 GB is krap, 8 GB is comfortabel.** Lokale AI-modellen (4–6 GB extra) passen hier niet bij, daarom is AI optioneel en enkel via een cloud-API.

### 21.2 Hardware-aanbeveling

| Doelplatform | Aanbeveling | Opmerking |
|---|---|---|
| Raspberry Pi 5 (8 GB) | ✅ Aanbevolen | ARMv8.2 → recente MongoDB werkt; genoeg RAM incl. monitoring |
| Raspberry Pi 5 (4 GB) | ⚠️ Haalbaar | Met strikte JVM-tuning + swap; monitoring eventueel enkel tijdens demo |
| Raspberry Pi 4 (4–8 GB) | ⚠️ Risico | Ondersteunt **geen MongoDB 5+** (vereist ARMv8.2-A) → MongoDB 4.4.x gebruiken |
| Cloud-VM 2 GB | ⚠️ Krap | Enkel met swap (2–4 GB) en zonder monitoring-profiel |
| Cloud-VM 4 GB (x86 of ARM) | ✅ Aanbevolen | Bv. kleine VPS of ARM-instance |

Gebruik op een Pi een **SSD via USB 3** in plaats van een SD-kaart: databases en swap op een SD-kaart zijn traag en slijten snel.

### 21.3 JVM- en Spring-tuning (per service)

Configureerbaar via `JAVA_TOOL_OPTIONS` in `docker-compose.yml` / root `.env`, zodat er niets in de code hoeft te veranderen:

| Instelling | Doel |
|---|---|
| `-XX:MaxRAMPercentage=75` (of vaste `-Xmx256m`) | Heap begrenzen binnen de container-limiet |
| `-XX:+UseSerialGC` | Minste geheugen-overhead bij kleine heaps en weinig cores |
| `-XX:TieredStopAtLevel=1` | Snellere opstart, minder JIT-geheugen |
| `-Xss512k` | Kleinere thread-stacks |
| `spring.main.lazy-initialization=true` | Lager opstartgeheugen (eerste request iets trager) |
| `server.tomcat.threads.max` verlagen (bv. 50) | Minder threads = minder geheugen |
| Kleine connection pools (Hikari `maximum-pool-size` 5) | Minder DB-verbindingen en geheugen |

**Alternatief (niet aanbevolen voor de deadline):** GraalVM native images halveren het geheugen ruwweg en starten bijna direct, maar de build is complexer en trager (zeker multi-arch). Eventueel als uitbreiding na de deadline.

### 21.4 Container-limieten & opstartvolgorde

- Elke service krijgt een `mem_limit` (bv. 320 MB voor services, 512 MB voor MongoDB) in `docker-compose.yml`, zodat één service het hele systeem niet kan laten crashen.
- `depends_on` met `condition: service_healthy` + healthchecks (Actuator `/actuator/health`), zodat services niet allemaal tegelijk opstarten — op een Pi vertraagt gelijktijdig opstarten van 7 JVM's alles sterk.
- `restart: unless-stopped` zodat services na een herstart van de Pi automatisch terugkomen.

### 21.5 Multi-architecture images

- Een Raspberry Pi is **arm64**, de meeste cloud-VM's en GitHub-runners **amd64**.
- GitHub Actions bouwt elke image voor beide platformen met `docker buildx` + QEMU (`linux/amd64,linux/arm64`) en pusht één multi-arch tag naar GHCR. Docker kiest op de Pi automatisch de juiste variant.
- Base image: `eclipse-temurin:21-jre` (multi-arch beschikbaar) of een kleinere variant (`-alpine` / distroless) — controleer dat de gekozen variant arm64 ondersteunt.
- Multi-stage Dockerfile (build-stage met JDK, runtime-stage enkel JRE) → kleinere images, sneller pullen op een trage verbinding.
- Bouw **niet** op de Pi zelf: enkel `docker compose pull` + `docker compose up -d`.

### 21.6 Databases

| Database | Keuze voor Pi/VM | Tuning |
|---|---|---|
| PostgreSQL | Officiële image (multi-arch), versie 16 | `shared_buffers` ±64–128 MB, `max_connections` laag (bv. 30) |
| MongoDB | Pi 5 / x86 / ARM-VM: 7.x · **Pi 4: 4.4.x** | `--wiredTigerCacheSizeGB 0.25` om het cachegebruik te begrenzen |

Let op: Spring Data MongoDB werkt met MongoDB 4.4, maar controleer of de gebruikte features (bv. transacties, indexen) door die versie ondersteund worden als je op een Pi 4 deployt.

### 21.7 Monitoring zuinig houden

- Prometheus: `scrape_interval: 30s` en `--storage.tsdb.retention.time=7d` (of size-limiet, bv. 500 MB).
- Grafana: enkel de dashboards die je nodig hebt; geen extra plugins.
- Monitoring staat in het Compose-profiel `monitoring`, zodat je het op een krappe machine kunt uitschakelen — voor de demo/beoordeling (bonuspunten) zet je het aan.

### 21.8 Profielen & omgevingen

| Profiel | Inhoud | Waar |
|---|---|---|
| *(standaard)* | Gateway, 6 services, PostgreSQL, MongoDB | Pi / VM / dev |
| `monitoring` | Prometheus, Grafana | Pi / VM (demo) / dev |
| `dev` | Mailpit (+ eventueel Ollama op een krachtige laptop) | Enkel dev-machine |

- In productie (Pi/VM) wijst de SMTP-config in de root `.env` naar een echte SMTP-server; in dev naar Mailpit.
- AI receptgeneratie: enkel aan als er een cloud-API-sleutel in `.env` staat; anders geeft `/recipes/generate` `503` en werkt de rest van de app normaal.
- Realtime meldingen blijven in de Flutter-app (SSE voor de boodschappenlijst, lokale notificaties voor vervaldatums) — dat kost de backend weinig extra geheugen.

### 21.9 Netwerk & bereikbaarheid

- Enkel de API Gateway (en eventueel Grafana) krijgt een publieke poort; alle andere services en databases blijven op het interne Docker-netwerk.
- Pi thuis: bereikbaar maken via een reverse proxy met HTTPS (bv. Caddy) of een tunnel (bv. Cloudflare Tunnel / Tailscale) in plaats van poorten open te zetten in de router.
- SSE-verbindingen (boodschappenlijst) blijven open: zorg dat de reverse proxy geen korte idle-timeout en geen response-buffering heeft voor `/menu/shopping-list/active/stream`.
