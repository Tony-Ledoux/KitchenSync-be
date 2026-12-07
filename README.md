# KitchenSync — back-end

Multi-tenant voedselbeheer per huishouden: inventaris met houdbaarheidsdata en bewaarregels, AI-weekmenu's (rekening houdend met wie er aanwezig is), real-time boodschappenlijsten, afvalhistoriek en vervalnotificaties.

**Volledige specificatie:** [`docs/kitchen-sync-spec.md`](docs/kitchen-sync-spec.md) · **Conventies voor (AI-)agents:** [`AGENTS.md`](AGENTS.md) · **AI-gebruik:** [`docs/ai-use.md`](docs/ai-use.md) · **API-docs:** [`docs/api/`](docs/api/index.md) · **Security:** [`SECURITY.md`](SECURITY.md) + [security-review](docs/project-doc.md#3-security-review--fase-6-dec-2026) · **Domeintermen:** [`docs/ubiquitous-language.md`](docs/ubiquitous-language.md)

## Architectuur

```
App (apart project)
    │
    ▼
api-gateway :8084  (Spring Cloud Gateway — JWT, rate limiting, routing, SSE)
    ├── auth-service            :8080  Identity & Household    PostgreSQL auth_db
    ├── inventory-service       :8081  Food Catalog + Inventory MongoDB  inventory_db
    ├── recipe-service          :8082  Recipe                  MySQL    recipe_db
    ├── menu-service            :8083  Menu                    MySQL    menu_db
    ├── shopping-list-service   :8085  Shopping List           PostgreSQL shopping_db
    └── notification-service    :8086  Notifications           stateless → Mailpit
```

**Auth-model** (hybride gateway-model, spec §10): alleen de gateway valideert het RS256-access-token (signatuur + expiry) en injecteert de claims als headers (`X-User-Id`, `X-Household-Id`, `X-Role`) + `X-Gateway-Secret`. Services trusten die headers + secret-guard en decoderen zelf geen JWT. Interne API's (`/internal/**`) draaien op `X-Internal-Secret` (fail-closed).

## Quickstart

Vereist: Docker met Compose v2, JDK 21 (voor bron-builds).

```powershell
git clone <repo>
cd KitchenSync-be
docker compose up -d --build
```

Poorten (services + DB's binden op `127.0.0.1` — alleen de gateway is publiek, zie [security-review](docs/project-doc.md#3-security-review--fase-6-dec-2026)):

| Component | Host-poort |
|---|---|
| api-gateway | 8084 |
| auth-service | 8080 (localhost-only) |
| inventory-service | 8081 (localhost-only) |
| recipe-service | 8082 (localhost-only) |
| menu-service | 8083 (localhost-only) |
| shopping-list-service | 8085 (localhost-only) |
| notification-service | 8086 (localhost-only) |
| PostgreSQL | 5432 (localhost-only) |
| MySQL | 3306 (localhost-only) |
| MongoDB | 27017 (localhost-only) |
| Mailpit UI | 8025 |

Health: `curl http://localhost:8084/actuator/health` (gateway) resp. `http://localhost:<port>/actuator/health`.

API-verkenning: Swagger UI per service (`http://localhost:8080/swagger-ui.html` e.d.) of de gecommitte snapshots in [`docs/api/`](docs/api/index.md).

## Bouwen & testen

```powershell
.\mvnw.cmd verify          # tests + ArchUnit + spotless:check (JDK 21 vereist)
.\mvnw.cmd -pl auth-service test   # één module
.\mvnw.cmd spotless:apply          # formatteren vóór commit
```

Demo/e2e-tegen een draaiende stack: `powershell -File tools\e2e\run-e2e.ps1` (register → huishouden → invite+QR → accept → admin-promotie → item → menu → lijst → SSE → rate-limit).

## Stack

Spring Boot **4.1.x** · Spring Cloud **2025.1 (Oakwood)** · Java **21** · MongoDB 8.0 · PostgreSQL 18 · MySQL 8.4 · Testcontainers · Caffeine (caching) · springdoc-openapi 3.x · Docker Compose.
Versie-keuzes + support-strategie: spec §11 · dependency-beleid: [`docs/project-doc.md`](docs/project-doc.md#1-dependency-beleid) · security: [`SECURITY.md`](SECURITY.md).

## Caching-afweging (spec §5.4)

**Caffeine in-process caches, TTL 300s** — geen Redis/broker (bewust: laag complexiteitsprofiel, één gateway-/service-instantie in dev). Caching zit uitsluitend in `adapter.out` (clients + repositories); het domein blijft puur en testbaar (ArchUnit-bewaakt).

| Laag | Wat | Waar | Verversing |
|---|---|---|---|
| 1 | Uitgaande client-calls (dietprofielen, catalogus-search, voorraad) | `adapter.out.clients` | TTL (max 5 min oud) |
| 2 | Server-side catalogus-queries | inventory/recipe-service | **directe invalidatie** op eigen mutaties |
| 3 | Auth-household-check | auth-service | TTL (max 5 min oud) |

**De bewust afweging**: klant-caches (laag 1 en 3) laten via TTL verlopen in plaats van invalidatie-events over de servicegrens te sturen — een mutatie is maximaal 5 minuten oud. Dit koopt simpliciteit (geen broker, geen event-plumbing) tegen een acceptabele stale-window. Data-intiteit-paden (SSE-stream, afvinken, `POST`-mutaties, waste-summary) zijn **nooit** gecast. Config: `CACHE_TTL_SECONDS` (default 300).

## Documentatie-index

| Document | Inhoud |
|---|---|
| [`docs/kitchen-sync-spec.md`](docs/kitchen-sync-spec.md) | Volledige specificatie: architectuur, DDD, API-contracten, seeds, fallback |
| [`docs/ai-use.md`](docs/ai-use.md) | Hoe agentic AI is ingezet (per fase, incl. eerlijke beperkingen) |
| [`docs/ubiquitous-language.md`](docs/ubiquitous-language.md) | Domeintermen (ubiquitous language) |
| [`docs/project-doc.md`](docs/project-doc.md) | Dependency-beleid · seed-herkomst/licenties · security-review fase 6 · beperking §8.29 · slice-historie |
| [`docs/api/`](docs/api/index.md) | OpenAPI-snapshots per service (code-first, snapshot-test in `mvn verify`) |
| [`AGENTS.md`](AGENTS.md) | Conventies + valkuilen voor (AI-)agents |
| [`SECURITY.md`](SECURITY.md) | Kwetsbaarheden rapporteren + beveiligingsmodel |
| Per-module `README.md` | Responsible, poort, DB, tests, afhankelijkheden |

## Seed-data

Alle seeds zijn **eigen gegenereerde sets** (licentiebewuste keuze): 90 GLOBAL producten (fictieve maar realistisch gevormde EAN-13's) en 25 GLOBAL recepten, plus hand-gecurateerde bewaarregels. Generator: `tools/seed-generator/`; herkomst + licensing: [`docs/project-doc.md`](docs/project-doc.md#2-seed-data-herkomst--licenties).

## Status

**Fase 1–6 afgerond** (spec §9): scaffold, auth, inventory, recipe, menu + shopping-list + notification + gateway, en polish (security-review, demo-script met QR-accept + admin-promotie, agent-readiness root-L3-gate, OpenAPI-snapshots per service, docs-consolidatie) — alle services met Flyway/Testcontainers/ArchUnit, compose-stack + full-stack-e2e bewezen, CI-groen.
