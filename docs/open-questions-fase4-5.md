# Open vragen fase 4 + 5 — verzameld dec 2026 (sessie "fase 4+5 autonomous")

> De gebruiker wilde even niet beschikbaar zijn en vroeg de agent fase 4 + 5 af te
> werken. Elke open vraag hieronder heeft een **default** — de agent werkt die default
> uit en markeert per slice waar een default is aangenomen. Overruling later is
> meestal een kleine refactor (impact per vraag vermeld).
>
> **Update dec 2026 (sessie 2)**: fase 4 (V1–V7) is af en gecommit met de defaults
> hieronder. Fase 5-slice 0 (JWT-trust-retrofit, V8/V18) is half af. De gebruiker
> doorloopt nu de defaults vóórdat fase 5 verder gaat — statussen per vraag zijn
> hieronder bijgewerkt; overruling na bevestiging = kleine refactor (impact vermeld).

Legenda: ✅ = met default uitgewerkt · 🔶 = default aangenomen, later te verifiëren · ⬜ = open

---

## Fase 4 (recipe-service)

### V1 (slice 4e) — Ratings-semantiek: upsert of meerdere ratings? ✅ OVERRULDT + refactor uitgevoerd (dec 2026)

- **Oorspronkelijke default (uitgevoerd, gecommit `824142a`)**: upsert per huishouden per
  recept — POST met bestaande rating werkt die bij (score + comment).
- **Gebruikersoverride (dec 2026)**: **meerdere ratings per huishouden toegestaan**; het
  gemiddelde/aantal aggregateert over ALLE rating-rijen (het huishouden kan multiple stems
  uitbrengen).
- **Benodigde refactor** (klein; schema needs geen migratie — er is géén unique-constraint op
  (recipe_id, household_id), de upsert zit puur in de applicatielaag):
  - `RatingUseCases`: upsert-tak (`findByRecipeIdAndHouseholdId` → bestaande bijwerken)
    vervangen door always-insert.
  - `RatingRepository`-port + adapters: `findByRecipeIdAndHouseholdId` vervallen (of alleen
    nog voor tests/audit).
  - Tests: upsert-test → "twee ratings van hetzelfde huishouden" + gemiddelde-over-rijen-assert.
  - Summary-logica (gemiddelde + aantal) blijft zoals is — die aggregateert al over alle rijen.

### V2 (slice 4d/4f + fase 5 §5.2) — Allergeen-model ontbreekt ✅ (uitgevoerd, gecommit; fase-5-menu-scoring volgt dit model)

- **Context**: spec §4.4 ("filter op tag/**allergeen**/scope") en §5.2 (hard
  allergeen-filter in menu-scoring) vragen allergeen-bewustzijn, maar **producten hebben
  geen allergenen** — alleen leden/dependents (auth-service). Zonder product-allergenen
  zijn beide spec-onderdelen niet implementeerbaar.
- **Opties**: (a) allergenen-veld op `Product` (Mongo is schemaless → additief, geen
  migratie; seeds krijgen allergenen), (b) fuzzy name-match (fragiel, afgewezen),
  (c) uitstellen (schendt §4.4/§5.2).
- **Default (uitgevoerd)**: **(a)** — optioneel `allergens`-veld (vrije strings,
  lowercase-genormaliseerd, idem-tag-patroon) op `Product`; seeds krijgen allergenen
  waar van toepassing (melk, eieren, gluten, noten, vis, …); inventory krijgt een
  interne route `GET /internal/products?allergens=…` (EAN's dat matchen); recipe-list
  krijgt herhaalbare parameter `avoidAllergen` (filter in de applicatielaag via de
  inventory-client, conform handoff-fase4); menu-scoring (fase 5) gebruikt dezelfde data.
- **Impact bij overruling**: inventory Product/DTO/seed + recipe-filter + menu-engine.

### V3 (slice 4f) — Semantiek `GET /api/recipes/available` + `missingOnly` ✅ (uitgevoerd, gecommit)

- **Context**: spec §4.4: "Altijd rule-based: welk bestaand recept past best bij huidige
  voorraad (`missingOnly=true`)". Dekking: §5.3 noemt "3/5 ingredienten aanwezig" als
  voorbeeld.
- **Default (uitgevoerd)**: ranking op **coverage** = (aantal ingredienten in voorraad
  / totaal), dalend; respons bevat per recept `matchedIngredients`/`missingIngredients`
  + `coverage`. `missingOnly=true` → alleen recepten met **nul** missende ingredienten
  ("nu te koken"); default `false` → alles, gerangschikt. Optioneel `minCoverage`
  (default 0).
- **Impact bij overruling**: alleen de filter-parameter + tests.

### V4 (slice 4f) — Generate-fallback (§5.3): 200+metadata of HTTP 409? ✅ (uitgevoerd, gecommit)

- **Context**: §5.3: "zonder LLM geeft het bestaande best passende recept terug … met
  een `409 RecipeNotGenerated`-achtige melding **in metadata**". Dubbellezig: HTTP-409
  of alleen een metadata-melding?
- **Default (uitgevoerd)**: **HTTP 200** met het bestaande beste recept + responsmetadata
  `generation: {performed: false, reason: "no-llm", fallbackRecipeId: …}`. Reden: een 409
  met een bruikbaar recept in de body is client-onvriendelijk; "in metadata" lezen wij als
  letterlijk metadata-veld. Geen gefingeerde recepten (spec-safe).
- **Impact bij overruling**: statuscode + 1 test.

### V5 (slice 4g) — Submit-queue-aggregatie over PRODUCT|RECIPE ✅ (uitgevoerd, gecommit)

- **Context**: spec §4.2: "Submit-queue over beide catalogustypes (gateway aggregaat of
  2 calls)".
- **Default (uit te werken)**: **géén gateway-aggregaat** — recipe-service exponent
  `GET /admin/submissions/recipes` (+ approve/reject op die paden); gateway-route
  `recipe-admin` **vóór** `inventory-admin` (§8.22/#37: eerste match wint). De app doet
  2 calls (inventory + recipe) en combineert client-side.
- **Impact bij overruling**: gateway-filter + route (en de admin-security-tests).

### V6 (slice 4j) — Recept-seeds: TheMealDB (spec §12.3) of eigen set (precedent 3j)? ✅ (uitgevoerd, gecommit)

- **Context**: spec §12.3 zegt "recepten uit TheMealDB (free tier)"; het repo bevat
  géén `ingredient-mapping.json` en de generator draait niet (geen netwerk in build).
  Voor **producten** koos de gebruiker in slice 3j bewust een **eigen gegenereerde set**
  om licentie-/gebruiksvoorbehouden te vermijden (docs/seed-attribution.md).
- **Default (uit te werken)**: **precedent 3j volgen** — 25 eigen gegenereerde GLOBAL
  recepten (`tools/seed-generator/generate-recipes.mjs`) die verwijzen naar EAN's uit de
  bestaande `global-products.json` (deterministische naam→EAN-mapping in de generator);
  `SeedRecipeRunner` (default uit, compose `SEED_RECIPES=true`); seed-attribution.md
  bijgewerkt. TheMealDB blijft een optie voor fase 6 als de gebruiker dat liever heeft.
- **Impact bij overruling**: alleen generator + seed-JSON + runner-input.

### V7 (slice 4e) — Mag je je eigen (privé-)recept beoordelen? ✅ (uitgevoerd, gecommit)

- **Default (uit te werken)**: **ja** — elk effectief recept (GLOBAL of eigen
  HOUSEHOLD/PENDING) kan beoordeeld worden; simpelst, geen spec-verbod. Alleen-GLOBAL
  is een één-regel-wijziging als de gebruiker dat liever heeft.

---

## Fase 5 (menu + shopping-list + notification + gateway + JWT-retrofit)

### V8 (slice 0 JWT-retrofit) — Gateway stript inkomende identiteits-headers ✅ (uitgevoerd, dec 2026: JwtAuthGlobalFilter strippt + injecteert; services fail-closed op secret)

- **Default (uit te werken)**: de gateway verwijdert **altijd** inkomende
  `X-User-Id`/`X-Household-Id`/`X-Role`/`X-Gateway-Secret`-headers van externe requests
  vóór injectie uit het gevalideerde JWT (spoofing-bypass dichten). Services weigeren
  requests zónder geldige `X-Gateway-Secret` (fail-closed, patroon
  `InternalSecretFilter`).

### V9 (fase 5) — Rate-limiter-implementatie (Redis erbij of in-memory?) 🔶

- **Context**: spec §8-mapping claimt "Spring Cloud Gateway RequestRateLimiter"; de
  standaard-`RateLimiter` is Redis-gebaseerd en Redis zit níét in compose.
- **Default (uit te werken)**: **eigen in-memory `RateLimiter`-implementatie**
  (Caffeine-token-buckets per IP) ingeplugd in `RequestRateLimiter` — houdt de
  spec-checkbox waar zonder nieuwe infra. Eén gateway-instantie = voldoende voor
  dev/school-doen. Limieten: 100/min `/api/**`, 10/min `/auth/login`, 30/min
  `/admin/**` (spec §4.7).
- **Impact bij overruling**: alleen de RateLimiter-bean + compose (Redis + env).

### V10 (fase 5) — Compose-poort-blootlegging 🔶

- **Context**: handoff-next: services-only-internal houden; alternatief "alleen
  `127.0.0.1:` binden"; fase 6 security-review checkt dit.
- **Default (uit te werken)**: **alle service-poorten op `127.0.0.1:` binden** (biedt
  nog steeds lokale dev/debug, blokkeert spoofing-bypass van buiten). De gateway
  (8084) blijft het enige publieke instap-punt. Volledig internal-only = fase 6-besluit.

### V11 (fase 5) — QR-library + invite-URL 🔶

- **Default (uit te werken)**: **ZXing** (`com.google.zxing:core`, Apache-2.0, puur Java,
  geen native deps) voor QR in notification-service (motivering in commit, AGENTS §5.5).
  Invite-URL: env `INVITE_BASE_URL` (dev-default `http://localhost:8084`); QR-payload =
  `{base}/invites/accept?token=…` (de open poort uit §4.1).

### V12 (fase 5) — Wie roept notification-service aan? ⬜

- **Context**: spec §4.7 noemt alleen de ontvangst-kant (`POST /internal/emails/*`).
  DeRoepers impliciet: auth (invite), inventory (expiring-digest + submission/reject),
  recipe (submission/reject).
- **Default (uit te werken)**: **clients wired in de aanroepende services** —
  auth/inventory/recipe krijgen een `notificationWebClient`-singleton (patroon §8.47)
  en roepen de interne mail-endpoints aan; notification-service blijft stateless
  (ontvangst → SMTP → Mailpit in dev). Fouten in mail-mutaties blokkeren de hoofdflow
  niet (log + doorgaan; mail is best-effort).

### V13 (fase 5) — Shopping-list: uit welk menu genereren? ⬜

- **Context**: §4.6 "Auto uit dit-weeks menu − voorraad"; er is géén menu-interne API in
  spec §4.7 (zie V17).
- **Default (uit te werken)**: generate gebruikt het **actieve menu van dit weekeinde**
  (maand-start; optionele `weekStart`-override in de request); geen menu → 409
  `no-menu-for-week`. `mustUseItems` komen als extra items op de lijst.

### V14 (fase 5) — SSE-infrastructuur ⬜

- **Default (uit te werken)**: `SseEmitter` (servlet MVC) + in-memory subscriber-registry
  per lijst; events `LIST_ITEM_ADDED/UPDATED/REMOVED` + `LIST_COMPLETED` (alle items
  afgevinkt → status COMPLETED + event). Gateway: SSE-passthrough (geen buffering);
  geverifieerd in de full-stack-e2e.

### V15 (fase 5) — LlmClient-port: één per service of gedeeld? ✅ (bevestigd dec 2026: port per service)

- **Beslissing (gebruiker, dec 2026)**: **port per service** — een dedicated llm-service is
  afgewogen (voordeel: centralized keys/prompts/adapter; nadeel: +1 service-boilerplate,
  afwijking van de spec-servicelijst, extra hop; rule-fallback moet bij de aanroeper blijven)
  en bewust verworpen. Default hieronder staat als uitvoeringsplan.

- **Default (uit te werken)**: **één `LlmClient`-port per service** die een LLM nodig
  heeft (menu + recipe), OpenAI-compatibele chat-completions-adapter in
  `adapter.out.clients`, timeout 15s, config `LLM_BASE_URL`/`LLM_API_KEY`/`LLM_MODEL` +
  `MENU_ENGINE=auto|rules|llm`. Fout/timeout/geen-sleutel → rule-based fallback (nooit
  faalbaar). Prompts als template-bestand + voorbeeld in test (AGENTS §6-conventie).

### V16 (fase 5) — Auth-interne diet-profiles-endpoint 🟡 (deels: endpoint + use-case gebouwd in auth, uncommitted; tests groen)

- **Context**: spec §4.7 lijst `GET /internal/households/{id}/diet-profiles` — bestaat
  nog níét in auth-service (gevonden dec 2026).
- **Default (uit te werken)**: **bouwen in fase 5** (menu-scoring heeft allergenen/
  preferenties/dislikes van leden + dependents nodig), secret-guarded als elke
  `/internal/**`-route.

### V17 (fase 5) — Menu-interne API voor shopping-list ⬜

- **Context**: shopping-list moet "uit dit-weeks menu" genereren, maar spec §4.7 kent
  géén menu-interne route.
- **Default (uit te werken)**: **`GET /internal/menus/active?householdId=…&weekStart=…`
  toevoegen aan menu-service** (secret-guarded, zelfde patroon) — consistent met de
  directe-REST-architectuur (geen broker). Spec §4.7-table later bijwerken (fase 6-docs).

### V18 (fase 5) — Volgorde JWT-retrofit 🟡 (uitvoering gestart: slice 0 half af, zie docs/handoff-next.md "Actuele staat")

- **Default (uit te werken)**: fase 4 (4d–4k) af op het **huidige** RS256-model (tests
  bestaan al), daarna **één "fase 5-slice 0: JWT-trust-retrofit"** vóór de nieuwe
  services (advies handoff-next, gebruikersbeslissing dec 2026). Nieuwe services
  (menu/shopping-list) bouwen direct op het header-model.

---

## Samenvatting defaults (TL;DR)

| # | Vraag | Default | Status |
|---|---|---|---|
| V1 | Ratings | ~~upsert~~ → **meerdere ratings per huishouden (gemiddeld)** | ✅ override uitgevoerd |
| V2 | Allergenen | veld op Product + interne route + `avoidAllergen`-filter | ✅ uitgevoerd |
| V3 | available | coverage-ranking; `missingOnly` = nul missend | ✅ uitgevoerd |
| V4 | generate-fallback | 200 + metadata (géén HTTP 409) | ✅ uitgevoerd |
| V5 | submit-queue | 2 calls, recipe-route vóór inventory-admin | ✅ uitgevoerd |
| V6 | recept-seeds | eigen set (precedent 3j), EAN-referenties naar product-seed | ✅ uitgevoerd |
| V7 | eigen recept rating | ja toegestaan | ✅ uitgevoerd |
| V8 | gateway-headers | altijd strippen + injecteren | ✅ uitgevoerd (JwtAuthGlobalFilter, dec 2026) |
| V9 | rate limit | in-memory RateLimiter (géén Redis) | ✅ uitgevoerd (Caffeine-buckets, dec 2026) |
| V10 | poorten | services op 127.0.0.1 | ✅ uitgevoerd (compose, dec 2026) |
| V11 | QR | ZXing + `INVITE_BASE_URL` | ✅ bevestigd (dec 2026) |
| V12 | mail-aanroepers | clients in auth/inventory/recipe; best-effort | ✅ bevestigd (dec 2026) |
| V13 | lijst-generate | actief menu dit weekeinde; 409 zonder menu | ✅ bevestigd (dec 2026) |
| V14 | SSE | SseEmitter + registry per lijst | ✅ bevestigd (dec 2026) |
| V15 | LLM | port per service; auto→rules-fallback | ✅ bevestigd (dec 2026; llm-service afgewogen & verworpen) |
| V16 | diet-profiles | auth-interne route bouwen | 🟡 bevestigd; deels gebouwd |
| V17 | menu-interne API | `GET /internal/menus/active` bouwen | ✅ bevestigd (dec 2026) |
| V18 | volgorde | fase 4 eerst, dan retrofit, dan nieuwe services | 🟡 retrofit half af |
