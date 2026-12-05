# Beperking §8.29 — Boot 4.1.3 negeert externe property-bronnen voor `spring.data.mongodb.*`

**Gemeten op 2026-12-05** met de inventory-service-image (Boot 4.1.3, Boot 4 Mongo-starter,
mongodb-driver 5.8.1). Dit document is het bewijs dat de bug bestaat en wat er wél/niet werkt.

## Symptoom

De app crasht in compose op `auto-index-creation` met `hosts=[localhost:27017]` — de
yml-placeholder-default (`mongodb://${MONGO_HOST:localhost}:${MONGO_PORT:27017}/inventory_db`)
wint, ook al staan alle externe overrides in de environment.

## Meetresultaten (elke run: `docker run` met de override + driver-log op `hosts=[...]`)

| Kanaal | Override | Resultaat |
|---|---|---|
| yml-default | — | `localhost:27017` (verwacht) |
| `-Dspring.data.mongodb.uri=mongodb://zzz-explicit:27099/probe` | system property | `localhost:27017` ❌ |
| `--spring.data.mongodb.uri=...` | commandline arg | `localhost:27017` ❌ |
| `SPRING_DATA_MONGODB_URI=...` | relaxed-binding env | `localhost:27017` ❌ |
| `MONGO_URI=...` + yml-placeholder `${MONGO_URI:...}` | placeholder via env | `localhost:27017` ❌ |
| `SPRING_APPLICATION_JSON="{...uri...}"` | JSON (parse't wel — geen JsonParseException) | `localhost:27017` ❌ |
| `-Dspring.config.location=file:...properties` met URI | externe ConfigData | `localhost:27017` ❌ |
| `/app/config/application.properties` met URI | externalized config dir | `localhost:27017` ❌ |
| **Testcontainers `@DynamicPropertySource`** | test-override | **WEL gebonden** ✅ (URI verschijnt in Environment) |
| **Testcontainers `@TestPropertySource`** | test-override | **WEL gebonden** ✅ |

## Conclusie

De Mongo-autoconfig leest `spring.data.mongodb.*` alleen uit de **ingebouwde** yml; élke
externe bron wordt genegeerd. In tests werkt de override wél (andere ConfigData-laag).
**Oorzaak nog niet opgelost** — volgende sessie: ConfigData-verwerkingsvolgorde van
genestte-yml-keys met placeholders (vergelijk §8.25-circular-reference-patroon) of een
Boot 4.1-regressie (controleren tegen spring-boot 4.1.4/Bug-tracker).

## Workaround (in code, compose-bewezen op mongo:27017)

`MongoClientUriCustomizer` (adapter.out.persistence) leest de URI **zelf**, in twee trappen:

1. `System.getenv("MONGO_URI")` — het compose-kanaal rechtstreeks (compose zet
   `MONGO_URI: mongodb://mongo:27017/inventory_db`); geen tussenkomst van de kapotte
   property-binding.
2. Fallback `environment.getProperty("spring.data.mongodb.uri")` — het Testcontainers-pad
   (`@DynamicPropertySource` bound wél).

**Tweede valkuil (gemeten)**: de customizer moet `@Order(Ordered.LOWEST_PRECEDENCE)` hebben.
Boot's eigen `StandardMongoClientSettingsBuilderCustomizer` (die de connection-details-URI
toepast) heeft een mutable order-veld met default **0** — een eigen customizer met order ≤ 0
wordt nadien overschreven. De eerste poging (`@Order(0)`) faalde daarom; lokaal geverifieerd
met `MONGO_URI=...zzz-local-test...` → driver-log `hosts=[zzz-local-test:27099]`, en in
compose → `hosts=[mongo:27017]` + health UP + 401's op /api-items en /admin-submissions.

Bewaakt door `MongoClientUriCustomizerTest` (env-var-wraak via package-private
overridable methode; MockEnvironment voor de property-fallback).

## Herhaling (ASCII-only, §8.20)

```bat
REM probe-json-final.cmd in tools/dev-jwt-keys of temp: toont hosts van de driver
docker run --rm -e SPRING_APPLICATION_JSON="{\"spring\":{\"data\":{\"mongodb\":{\"uri\":\"mongodb://zzz-explicit:27099/probe\"}}},\"server\":{\"port\":0}}" --entrypoint sh kitchensync/inventory-service:0.0.1 -c "java -jar /app/app.jar 2>&1 | grep -m1 -oE 'hosts=\[[^]]*\]|JsonParseException'"
```

Verwacht vóór de fix: `hosts=[localhost:27017]`. Na de fix (customizer) in de echte
compose-run: `hosts=[mongo:27017]` + `Started InventoryServiceApplication`.
