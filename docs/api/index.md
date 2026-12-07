# API-documentatie — KitchenSync

> De bron van waarheid per service: `docs/api/<service>.yaml` — gegenereerd uit de
> controllers (code-first, springdoc 3.x) en bewaakt door een snapshot-test in
> `mvn verify`. Dit README-document is de entrypoint (agent-readiness: api-docs).

## Per service

| Service | Docs | Snapshot-test |
|---|---|---|
| auth-service | [`auth-service.yaml`](auth-service.yaml) | `OpenApiSnapshotTest` (regenerate: `mvn -Popenapi test`) |
| inventory-service | volgt per fase (spec §4.3) | — |
| recipe-service | volgt per fase (spec §4.4) | — |
| menu-service | volgt per fase (spec §4.5) | — |
| shopping-list-service | volgt per fase (spec §4.6) | — |
| notification-service | volgt per fase (spec §4.7) | — |

## Conventies

- **Code-first**: docs worden uit de controllers + `@Schema`-annotaties gegenereerd —
  nooit handmatig onderhouden (beslissing fase 2-voorbereiding, zie [`README.md`](README.md)).
- **Formaat**: OpenAPI 3.1, volledig (request/response-schema's, security schemes,
  RFC-7807-error-responses).
- **Auth-model** (golden source: spec §4.7): alle endpoints vereisen een geldig JWT
  behalve register/login/invite-accept (geen identificatie bekend) en `/internal/**`
  (service-to-service, `X-Internal-Secret`). Sinds fase 5 valideert de **gateway** het
  RS256-token één keer en stuurt de claims als headers door (hybride gateway-model,
  spec §10) — zie [`../security-review-fase6.md`](../security-review-fase6.md).
- **Pad-conventie**: het pad van een endpoint is identiek aan het publieke gateway-pad
  (geen RewritePath).

## Genereren / verversen

```powershell
.\mvnw.cmd -pl auth-service test -Popenapi   # schrijft docs/api/auth-service.yaml opnieuw
```

De snapshot-test faalt rood bij afwijking (drift-detectie) met een regenerate-hint.
