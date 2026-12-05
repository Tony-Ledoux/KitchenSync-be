# KitchenSync — back-end

Multi-tenant voedselbeheer per huishouden: inventaris met houdbaarheidsdata en bewaarregels, AI-weekmenu's (rekening houdend met wie er aanwezig is), real-time boodschappenlijsten, afvalhistoriek en vervalnotificaties.

**Volledige specificatie:** [`docs/kitchen-sync-spec.md`](docs/kitchen-sync-spec.md) · **Conventies voor (AI-)agents:** [`AGENTS.md`](AGENTS.md) · **AI-gebruik:** [`docs/ai-use.md`](docs/ai-use.md)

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

## Quickstart

Vereist: Docker met Compose v2, JDK 21 (voor bron-builds).

```powershell
git clone <repo>
cd KitchenSync-be
docker compose up -d --build
```

Poorten:

| Component | Host-poort |
|---|---|
| api-gateway | 8084 |
| auth-service | 8080 |
| inventory-service | 8081 |
| recipe-service | 8082 |
| menu-service | 8083 |
| shopping-list-service | 8085 |
| notification-service | 8086 |
| PostgreSQL | 5432 |
| MySQL | 3306 |
| MongoDB | 27017 |
| Mailpit UI | 8025 |

Health: `curl http://localhost:8084/actuator/health` (gateway) resp. `http://localhost:<port>/actuator/health`.

## Bouwen & testen

```powershell
.\mvnw.cmd verify          # tests + ArchUnit + spotless:check (JDK 21 vereist)
.\mvnw.cmd -pl auth-service test   # één module
.\mvnw.cmd spotless:apply          # formatteren vóór commit
```

## Stack

Spring Boot **4.1.x** · Spring Cloud **2025.1 (Oakwood)** · Java **21** · MongoDB 8.0 · PostgreSQL 18 · MySQL 8.4 · Testcontainers · Caffeine (caching) · Docker Compose.
Versie-keuzes + support-strategie: spec §11 · dependency-beleid: [`docs/dependency-policy.md`](docs/dependency-policy.md) · security: [`SECURITY.md`](SECURITY.md).

## Documentatie-index

| Document | Inhoud |
|---|---|
| [`docs/kitchen-sync-spec.md`](docs/kitchen-sync-spec.md) | Volledige specificatie: architectuur, DDD, API-contracten, seeds, fallback |
| [`AGENTS.md`](AGENTS.md) | Conventies + valkuilen voor (AI-)agents |
| [`docs/ai-use.md`](docs/ai-use.md) | Hoe agentic AI is ingezet |
| [`docs/dependency-policy.md`](docs/dependency-policy.md) | Support- en upgrade-beleid |
| [`SECURITY.md`](SECURITY.md) | Kwetsbaarheden rapporteren |
| Per-module `README.md` | Responsible, poort, DB, tests, afhankelijkheden |

## Seed-data

Productcatalogus (echte EAN-13) uit Open Food Facts; recepten uit TheMealDB; bewaarregels hand-gecurateerd. Afgeleide JSON gecommit via `tools/seed-generator/` —Licenties & attribution: [`docs/seed-attribution.md`](docs/seed-attribution.md).

## Status

Fase 1 (scaffold) afgerond: monorepo, 7 modules, compose-infra, CI. Business-logica volgt per faseplan (spec §9).