# menu-service

**Bounded context:** Menu — weekmenu's (`menus`, `menu_items` met `recipe_id`-referenties naar de Recipe-context), AI-/rule-based selectie uit de receptcatalogus, rekening houdend met aanwezige leden (`presentMemberIds`/`presentDependentIds` per request) en hun preferenties.

- **Poort:** 8083 (intern; publiek via gateway `/api/menus/**`)
- **Database:** MySQL `menu_db` (tabellen: `menus`, `menu_items`)
- **API-contracten:** spec §4.5
- **AI-engine:** `MenuGenerationStrategy` met `RuleBasedMenuStrategy` (altijd) + `LlmMenuStrategy` (optioneel); `MENU_ENGINE=auto|rules|llm` (spec §5)
- **Tests:** unit (scoring-engine) + Testcontainers MySQL (fase 5)

## Bouwen & testen

```powershell
.\mvnw.cmd -pl menu-service test   # vanaf repo-root
```

## Afhankelijkheden

- MySQL (compose: `mysql:8.4`)
- auth-service (`/internal/households/{id}/diet-profiles`) — fase 5
- recipe-service (`/internal/recipes/...`) — fase 5
- LLM (optioneel; `LLM_BASE_URL`/`LLM_API_KEY`; fallback naar rules)