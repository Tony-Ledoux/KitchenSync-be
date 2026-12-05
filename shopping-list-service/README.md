# shopping-list-service

**Bounded context:** Shopping List — lijsten die **afgeleid** worden uit het weekmenu ( ingredienten − voorraad) aangevuld met handmatige items; afvinken met **real-time sync via SSE** (`LIST_ITEM_ADDED/UPDATED/REMOVED`, `LIST_COMPLETED`).

- **Poort:** 8085 (intern; publiek via gateway `/api/shopping-lists/**`)
- **Database:** PostgreSQL `shopping_db` (tabellen: `shopping_lists`, `list_items`)
- **API-contracten:** spec §4.6
- **Real-time:** SSE-stream (`GET /api/shopping-lists/{id}/stream`); gateway laat SSE door
- **Tests:** unit (lijstberekening) + Testcontainers PostgreSQL + SSE-test (fase 5)

## Bouwen & testen

```powershell
.\mvnw.cmd -pl shopping-list-service test   # vanaf repo-root
```

## Afhankelijkheden

- PostgreSQL (compose: `postgres:18`)
- recipe-service (ingredienten van menu-recepten) — fase 5
- inventory-service (beschikbare voorraad) — fase 5