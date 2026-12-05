# Bijdragen aan KitchenSync

Dit project is een schoolopdracht met een strak afgebakend ontwerp. Voor wijzigungen geldt:

## Verplichte context

1. Lees [`AGENTS.md`](AGENTS.md) (conventies, valkuilen, DDD-regels).
2. Lees [`docs/kitchen-sync-spec.md`](docs/kitchen-sync-spec.md) de betreffende sectie(s).
3. Domeintermen: [`docs/ubiquitous-language.md`](docs/ubiquitous-language.md) — gebruik de termen uit de spec, niet je eigen synoniemen.

## Workflow

1. **Kleine wijzigingen**: branch + conventional commit (`feat:`, `fix:`, `test:`, `docs:`, `chore:`, `refactor:`).
2. **Architectuurwijzigingen**: eerst de spec aanpassen (versinghogen in de header + beslissingslog §10), dan code. De spec is leidend.
3. **Testen**: `.\mvnw.cmd verify` moet groen zijn vóór elke commit. Nieuw gedrag = nieuwe tests (domein + integratie, spec §6). "Later testen" is niet toegestaan.
4. **Formatteren**: `.\mvnw.cmd spotless:apply` voor de commit.
5. **Fase-afsluiting** (agents en mensen): `docs/ai-use.md` verplicht bijwerken vóór de fase-commit + AGENTS.md §10-checklist. Zie [`AGENTS.md`](AGENTS.md) §5.6 — de gebruiker hoeft dit niet te herinneren.

## Vaste keuzes (niet zomaar herzien)

| Beslissing | Vastlegging |
|---|---|
| Stack-versies (Boot 4.1.x, Cloud 2025.1, Java 21, Lombok via BOM) | spec §11 |
| Caching (Caffeine TTL 300s, 3 lagen, adapter.out) | spec §5.4 |
| Seed-data (afgeleide JSON + generator, OFF/TheMealDB-attributie) | spec §12 |
| Rollen (OWNER/MEMBER + global ADMIN), submit-queue, fork | spec §4.2 |
| Communicatie: directe REST + SSE, geen broker | spec §2.6 |

## AI-agents

Agents mogen meewerken (zie [`docs/ai-use.md`](docs/ai-use.md)), maar: geen stilzwijgende dependency-bumps, geen layer-schendingen (ArchUnit bewaakt dat), en geen commits zonder menselijke review van de diff.