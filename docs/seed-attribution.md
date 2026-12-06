# Seed-attribution — waar komt de data vandaan?

Conform AGENTS §7-commando's en de opdracht-eis "dat bronnen + licenties": dit document
legt vast welke seed-data is gegenereerd en waarom er geen licentie-vragen zijn.

## Fase 3j — GLOBAL catalogus-producten (inventory-service)

| Item | Bron | Licentie |
|---|---|---|
| `inventory-service/src/main/resources/seed/global-products.json` (90 producten) | **Eigen gegenereerde set** (`tools/seed-generator/generate.mjs`) | Eigen werk — geen externe licentie |

- **Herkomst**: realistische NL-supermarktproducten (zuivel, vlees, vis, groente, fruit,
  brood, dranken, conserven, snacks, bevroren, sauzen/kruiden, eieren/ontbijt), met
  **echte EAN-13-checkdigits** (mod-10 berekend uit een 871-prefix — NL-landcode).
- **Geen externe databron** (geen Open Food Facts e.d.): de gebruiker koos in de
  vraagronde (slice 3j) bewust een eigen set om licentie-/gebruiksvoorbehouden te
  vermijden. Productnamen/beschrijven zijn generiek en niet-merkgerecht.
- **EAN's**: 871-prefix + oplopende 12-cijfer-prefix + berekende checkdigit. Dit zijn
  **niet-gereserveerde, fictieve** EAN's; ze dienen uitsluitend als realistische testdata.
  Voor productie zou een echte GS1-toewijzing nodig zijn.
- **Regenereren**: `node tools/seed-generator/generate.mjs` (schrijft het JSON-bestand;
  ASCII-only, `node --check` gecontroleerd — AGENTS §8.20).
- **Laden**: `SeedProductRunner` (inventory-service) bij opstarten, idempotent via
  `findGlobalByEan13`; default UIT (`inventory.seed.enabled=false`), compose zet
  `SEED_PRODUCTS=true`.

## Fase 4j — GLOBAL recepten-seeds (recipe-service)

| Item | Bron | Licentie |
|---|---|---|
| `recipe-service/src/main/resources/seed/global-recipes.json` (25 recepten) | **Eigen gegenereerde set** (`tools/seed-generator/generate-recipes.mjs`) | Eigen werk — geen externe licentie |

- **Herkomst**: 25 realistische NL-gezinsrecepten (pasta, soep, oven, vis, ontbijt, salade,
  dessert), elk verwijzend naar **EAN's uit de product-seed**
  (`inventory-service/.../global-products.json`, eveneens eigen werk — zie hierboven).
  `RecipeIngredient` eist 13-cijferige EAN's; de available-scoring en het
  allergeen-filter werken op diezelfde EAN's.
- **Geen TheMealDB** (ondanks de eerdere slice-tekst "TheMealDB-afgeleid"): de gebruiker
  koos in slice 3j bewust een **eigen product-set** om licentie-/gebruiksvoorbehouden te
  vermijden; recepten volgen dat precedent (default V6,
  `docs/open-questions-fase4-5.md`). De bestaande product- set is dan ook de enige
  betrouwbare EAN-bron in de repo.
- **Deterministisch**: naam→EAN-mapping uit de product-seed; sanity-checks (unieke naam,
  servings ≥ 1, ≥ 1 ingredient, geen dubbele EAN per recept).
- **Regenereren**: `node tools/seed-generator/generate-recipes.mjs` (ASCII-only,
  `node --check` gecontroleerd — AGENTS §8.20).
- **Laden**: `SeedRecipeRunner` (recipe-service) bij opstarten, idempotent via
  naam-check (case-insensitive); default UIT (`recipe.seed.enabled=false`), compose zet
  `SEED_RECIPES=true`.

## Fase 1/2/3 — overige seeds

- `auth-service` seed-admin (`SeedAdminRunner`): e-mail/wachtwoord uit env
  (`ADMIN_EMAIL`/`ADMIN_PASSWORD`) — geen data-licentie.
- Testdata in tests is verzonnen en hoort niet bij de seeds.
