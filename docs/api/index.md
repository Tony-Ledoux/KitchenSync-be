# API-documentatie — KitchenSync

> De bron van waarheid per service: `docs/api/<service>.yaml` — gegenereerd uit de
> controllers (code-first, springdoc 3.x) en bewaakt door een snapshot-test in
> `mvn verify`. Dit README-document is de entrypoint (agent-readiness: api-docs).

## Per service

| Service | Docs | Stack | Snapshot-test |
|---|---|---|---|
| api-gateway | [`api-gateway.yaml`](api-gateway.yaml) | WebFlux (springdoc-webflux) | `OpenApiSnapshotTest` (WebTestClient) |
| auth-service | [`auth-service.yaml`](auth-service.yaml) | servlet-MVC | `OpenApiSnapshotTest` (RestTestClient) |
| inventory-service | [`inventory-service.yaml`](inventory-service.yaml) | servlet-MVC | `OpenApiSnapshotTest` (RestTestClient + Mongo) |
| recipe-service | [`recipe-service.yaml`](recipe-service.yaml) | servlet-MVC | `OpenApiSnapshotTest` (RestTestClient + MySQL) |
| menu-service | [`menu-service.yaml`](menu-service.yaml) | servlet-MVC | `OpenApiSnapshotTest` (RestTestClient + MySQL) |
| shopping-list-service | [`shopping-list-service.yaml`](shopping-list-service.yaml) | servlet-MVC | `OpenApiSnapshotTest` (RestTestClient + PostgreSQL) |
| notification-service | [`notification-service.yaml`](notification-service.yaml) | servlet-MVC | `OpenApiSnapshotTest` (RestTestClient) |

## Conventies

- **Code-first**: docs worden uit de controllers + `@Schema`-annotaties gegenereerd —
  nooit handmatig onderhouden (beslissing fase 2-voorbereiding, zie [`README.md`](README.md)).
- **Formaat**: OpenAPI 3.1, volledig (request/response-schema's, security schemes,
  RFC-7807-error-responses).
- **Auth-model** (golden source: spec §4.7): alle endpoints vereisen een geldig JWT
  behalve register/login/invite-accept (geen identificatie bekend) en `/internal/**`
  (service-to-service, `X-Internal-Secret`). Sinds fase 5 valideert de **gateway** het
  RS256-token één keer en stuurt de claims als headers door (hybride gateway-model,
  spec §10) — zie [`../project-doc.md`](../project-doc.md#3-security-review--fase-6-dec-2026).
- **Pad-conventie**: het pad van een endpoint is identiek aan het publieke gateway-pad
  (geen RewritePath).

## Genereren / verversen

```powershell
# Per service (snapshot opnieuw schrijven na endpoint-wijzigingen):
.\mvnw.cmd -pl auth-service test -Popenapi
.\mvnw.cmd -pl inventory-service test -Popenapi
.\mvnw.cmd -pl recipe-service test -Popenapi
.\mvnw.cmd -pl menu-service test -Popenapi
.\mvnw.cmd -pl shopping-list-service test -Popenapi
.\mvnw.cmd -pl notification-service test -Popenapi
.\mvnw.cmd -pl api-gateway test -Popenapi
```

De snapshot-test faalt rood bij afwijking (drift-detectie) met een regenerate-hint.
