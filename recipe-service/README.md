# recipe-service

**Bounded context:** Recipe — receptcatalogus (scope-governance), ingredienten (EAN-referenties naar de productcatalogus), ratings, AI-receptgeneratie (optioneel via `LlmClient`-port), `/recipes/available` (altijd rule-based).

- **Poort:** 8082 (intern; publiek via gateway `/api/recipes/**`; admin-recepten via `/admin/**`)
- **Database:** MySQL `recipe_db` (tabellen: `recipes`, `recipe_ingredients`, `recipe_tags`, `ratings`)
- **API-contracten:** spec §4.4 + §4.2 (admin-recepten) + §4.7
- **Tests:** unit (beschikbaarheidslogica) + Testcontainers MySQL (fase 4)

## Bouwen & testen

```powershell
.\mvnw.cmd -pl recipe-service test   # vanaf repo-root
```

## Afhankelijkheden

- MySQL (compose: `mysql:8.4`)
- inventory-service (EAN-resolutie ingredienten) — fase 4
- LLM (optioneel; `LLM_BASE_URL`/`LLM_API_KEY`; zonder sleutel: rule-based, fase 4)