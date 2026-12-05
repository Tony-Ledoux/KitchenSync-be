# Ubiquitous Language — KitchenSync

> De gedeelde taal van het team (en van AI-agents die aan deze repo werken).
> Bron: `docs/kitchen-sync-spec.md` §3. Dit document is de **uitbreiding** daarvan:
> per bounded context de exacte betekenis, inclusief wat een term níét is.
>
> Regels:
> - Gebruik deze termen in code, API's, tests en communicatie — synoniemen verwarren.
> - Nieuwe term? Eerst hier toevoegen, dan coderen (AGENTS.md §5.1: context-first).
> - De Engelse term staat vast; de Nederlandse beschrijving is uitleg, geen code-taal.

---

## 1. Identity & Household (auth-service)

| Term | Betekenis | Let op |
|---|---|---|
| **User** | Account met login; kan lid zijn van meerdere households | Is níét per definitie een lid van één huishouden. Een user zonder huishouden (admin, seed-admin) logt in zonder hh-token |
| **GlobalRole** | `USER \| ADMIN` — account-breed, niet per huishouden | `ADMIN` geeft rechten over de catalogus, niet over households |
| **Household** | Tenant; het huishouden dat de keuken deelt | Ís de tenant-grens: elke query filtert hierop (tenant-isolatie, ArchUnit-regel 4) |
| **Member** | Volwassen lid (User) van een household, met rol | = `Membership`; "lid" is altijd per huishouden, nooit absoluut |
| **MemberRole** | `OWNER \| MEMBER` binnen één huishouden | `OWNER` kan leden/invites beheren; `MEMBER` kan uitnodigen |
| **Membership** | Het lidmaatschap zelf (User ↔ Household + rol + joined_at) | Meervoudige huishoudens zijn expliciet toegestaan |
| **Dependent** | Kind zonder profiel/account; beheerd door leden | Heeft GEEN login; voorkeuren tellen mee in menu-AI |
| **Invite** | Uitnodiging voor een huishouden: single-use, TTL 7d | Token is een UUID-string; status `PENDING → ACCEPTED \| REVOKED` |
| **MemberPreferences** | Eigen dieetprofiel (allergenen/preferenties/dislikes) per user+household | Afgeschermd van Dependent-profielen (ander object) |
| **Access token** | RS256-JWT (sub, email, role, hh, hhRole), TTL 15 min | De enige token waar services mee authoriseren |
| **Refresh token** | 256-bit random token (geen JWT), TTL 30d, SHA-256-hash in DB | Single-use met rotatie; bound aan user+household (tenant-bewaking) |
| **Seed-admin** | Admin-account uit `.env` (`ADMIN_EMAIL`/`ADMIN_PASSWORD`), upsert bij start | Heeft doorgaans géén huishouden — logt in zonder hh-context |

## 2. Food Catalog + Inventory (inventory-service)

| Term | Betekenis | Let op |
|---|---|---|
| **Product** | Catalogus-product (EAN-13, bewaarregels) | Catalogus-entry, niet het fysieke voorraad-item |
| **Item** | Voedselitem in de voorraad van één household | `productId` optioneel (handmatig item zonder catalogus-entry) |
| **StorageRule** | Shelf-life per opslaglocatie + verboden combinaties | `forbiddenLocations` → 422 bij violatie (eieren nooit in vriezer) |
| **Scope** | Zichtbaarheid: `GLOBAL \| PENDING \| HOUSEHOLD` | Bepaalt de "effectieve catalogus-query" van een huishouden |
| **Submission** | Privé entry ingediend ter goedkeuring (`scope=PENDING`) | Admin-goedkeuring → `GLOBAL`; afkeuring → terug naar `HOUSEHOLD` + notification |
| **Fork** | Privé kopie van een GLOBAL entry (`forkedFromProductId`) | Aanpasbaar door het eigen huishouden zonder de global te wijzigen |
| **DiscardedItem** | Historiek-record met reden (`EXPIRED \| SPOILED \| OTHER`) | Bron van `GET /api/waste/summary`; **nooit gecast** (§5.4) |

## 3. Recipe (recipe-service)

| Term | Betekenis | Let op |
|---|---|---|
| **Recipe** | Bekend recept uit de catalogus | Scope-model idem als Product (§2) |
| **MenuItem** | Verwijzing naar `Recipe` + dag + porties | Bewust ándere context: menu verwijst, recept bezit (diemdomein) |
| **Rating** | Beoordeling (1–5) door een household | Hoort bij recipe-context, niet bij menu |

## 4. Menu (menu-service)

| Term | Betekenis | Let op |
|---|---|---|
| **Menu** | Weekmenu: `householdId + weekStart + engine` | `engine: RULES \| LLM`; LLM-altijd met rule-based fallback |
| **PresentMembers** | **Per request** meegegeven: wie is deze week aanwezig | Bewuste keuze: geen schedule-engine (co-ouderschap exact per week) |
| **PresentDependents** | Idem voor kinderen zonder account | Verplichte input voor menu-selectie |

## 5. Shopping List (shopping-list-service)

| Term | Betekenis | Let op |
|---|---|---|
| **ShoppingList** | Afgeleide lijst uit menu + voorraad + handmatig | `status: DRAFT \| ACTIVE \| COMPLETED` |
| **ListItem** | Item op de lijst, met `source: MENU \| RECIPE \| MANUAL` | `checked_off` + **SSE-broadcast**; stream is **nooit gecast** (§5.4) |

## 6. Notifications (notification-service)

| Term | Betekenis | Let op |
|---|---|---|
| **ExpiringDigest** | E-mailnotificatie voor items die binnen N dagen verlopen | Stateless; geen DB |
| **InviteEmail** | Uitnodigingslink + **QR-code** (QR-payload = accept-URL) | QR wordt hier gegenereerd, niet in auth-service |
| **SubmissionEmail** | Nieuwe PENDING entry → ADMIN; afkeuring → submitter | Twee richtingen, één endpoint-pair |

---

## 7. Synoniemen die NIET gebruikt mogen worden

| Verkeerd | Correct | Waarom |
|---|---|---|
| "Account" i.p.v. User | User | Eén term per ding |
| "Gezinslid" i.p.v. Member | Member | Member = Membership (role-bound) |
| "Kind" i.p.v. Dependent | Dependent | Dependent heeft geen account |
| "Boodschappenbon" i.p.v. ShoppingList | ShoppingList | — |
| "Voorraad-item" i.p.v. Item | Item | Catalogus-entry is Product |
| "Huishouden" als user-meervoud | Household (tenant) / Members | Tenant ≠ persoon |
