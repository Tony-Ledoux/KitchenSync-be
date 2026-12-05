# api-gateway

**Rol:** één publiek entrypoint vóór alle services — routing, **JWT-validatie (RS256)**, **rate limiting** (schoolopdracht 2.5), `X-Household-Id`-validatie, SSE passthrough, en `/internal/**`-blokkade.

- **Poort:** 8084 (publiek entrypoint)
- **Stack:** Spring Cloud Gateway Server WebFlux (Cloud 2025.1)
- **Route-mapping:** spec §4; auth-model: alles vereist JWT behalve register/login/invite-accept (geen identificatie bekend); `/admin/**` USER + ADMIN-claim; `/internal/**` → 404 van buitenaf
- **Rate limiting:** 100 req/min `/api/**`, 30 req/min `/admin/**`, 10 req/min `/auth/login` (RequestRateLimiter, fase 5)
- **Tests:** context + health smoke test; router-integratietests (fase 5)

## Bouwen & testen

```powershell
.\mvnw.cmd -pl api-gateway test   # vanaf repo-root
```

## Valkuilen

- Starter = `spring-cloud-starter-gateway-server-webflux`, property-root = `spring.cloud.gateway.server.webflux.*` (AGENTS.md §8.1). Oude `spring.cloud.gateway.routes:`-blokken binden stil.