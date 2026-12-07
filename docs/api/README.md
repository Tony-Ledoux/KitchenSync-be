# OpenAPI — KitchenSync

## Beslissing (fase 2-voorbereiding)

| Aspect | Keuze |
|---|---|
| Aanpak | **Code-first** met springdoc-openapi — de spec wordt uit de controllers + annotations gegenereerd, niet handmatig onderhouden |
| Scope | **Per-service documenten** (auth, inventory, recipe, menu, shopping-list, notification); één gecombineerd publiek document komt later voor de Flutter-app |
| Formaat | **OpenAPI 3.1**, volledig: request/response-schema's, voorbeelden, security schemes, RFC-7807-error-responses |
| Locatie | `docs/api/<service>.yaml` — gecommit als snapshot (map heet `docs/api` zodat de agent-readiness-check `docs/api*` vindt; vandaar fase 6) |
| Validatie | **Snapshot-test per service** in `mvn verify`: haalt `/v3/api-docs` op uit de draaiende app, normaliseert (servers/ports/geen willekeurige velden), vergelijkt met de snapshot. Afwijking = rode test + regenerate-hint. Optioneel: `mvn -Popenapi verify` schrijft de snapshots opnieuw. |
| Swagger UI | In dev/compose aan (`/swagger-ui.html`, `/v3/api-docs`), in prod-profile uit (`springdoc.api-docs.enabled=false`) |
| Tooling | springdoc-openapi **3.x** (Boot 4.1-compatibel; 2.x faalt op Boot 4) — starter `springdoc-openapi-starter-webmvc-api` per service, `-ui` alleen in dev |

## Auth-model (golden source: spec §4.7)

- **Alle endpoints vereisen een geldig JWT** (bearer), behalve:
  - endpoints zonder bekende identificatie: `POST /auth/register`, `POST /auth/login`, `POST /invites/accept`;
  - `/internal/**` — service-to-service via `X-Internal-Secret`, van buitenaf `404`.
- `/admin/**` vereist geldig JWT **plus** `role=ADMIN`-claim (403 anders) — rolcheck bovenop de JWT-check.
- Huishouden-context: `X-Household-Id`-header, gevalideerd tegen de token-claims.

## Pad-conventie

Het pad van een endpoint is **identiek** aan het publieke gateway-pad (geen RewritePath). Per-service OpenAPI-docs tonen dus direct de paden die de app aanroept.

## Volgorde in fase 2

1. springdoc-dependency + config (api + ui, dev/prod-gedrag)
2. DTO's + controllers van auth-service volgens spec §4.1/§4.2 (padvolgorde: `/auth/**`, `/api/households/**`, `/api/invites/**`, `/api/dependents/**`, `/admin/users/**`)
3. JWT-security-scheme + RFC-7807-foutresponses in de gegenereerde docs
4. Snapshot-test + eerste `docs/api/auth-service.yaml`
5. `mvn verify` groen → commit (code + docs + ai-use + AGENTS.md §8)
