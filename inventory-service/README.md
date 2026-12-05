# inventory-service

**Bounded contexts:** Food Catalog (producten met EAN-13 + bewaarregels, scope-governance GLOBAL/PENDING/HOUSEHOLD) + Inventory (items per huishouden, opslaglocatie, vervalherberekening, afvalhistoriek, expiring-scheduler).

- **Poort:** 8081 (intern; publiek via gateway `/api/items/**`, `/api/catalog/**`, `/api/waste/**`; admin-producten via `/admin/**`)
- **Database:** MongoDB `inventory_db` (collections: `products`, `items`, `discard_history`)
- **API-contracten:** spec §4.3 + §4.2 (admin-producten) + §4.7
- **Caching:** server-side catalogus (§5.4 laag 2, TTL 300s)
- **Tests:** unit (bewaarregels, tenant-filter) + Testcontainers MongoDB (fase 3)

## Bouwen & testen

```powershell
.\mvnw.cmd -pl inventory-service test   # vanaf repo-root
```

## Afhankelijkheden

- MongoDB (compose: `mongo:8.0`)
- notification-service (expiring digest) — fase 5