# Agent-readiness — aggregaat

> Gegenereerd door `tools/readiness/aggregate.mjs` — **niet handmatig bewerken**.
> Policy: per subfolder evalueren; de root-score is de **mediaan** van alle module-uitkomsten
> (gebruikersbeslissing, zie het script-headercommentaar). Fase 6: daarnaast een **root-run**
> (repo-infra: CI, docs, security-bestanden tellen daar wel) — de **gate** is
> max(per-module-mediaan, root-niveau), doel L3 (gebruikersbeslissing dec 2026).

| Module | Niveau | Score |
|---|---|---|
| api-gateway | 1 | 14% |
| auth-service | 1 | 17% |
| inventory-service | 1 | 17% |
| recipe-service | 1 | 17% |
| menu-service | 1 | 17% |
| shopping-list-service | 1 | 17% |
| notification-service | 1 | 14% |

## Root-run (repo-infra, fase 6)

- **Niveau:** 3
- **Score:** 72%

## Per-module mediaan (historische meetwijze)

- **Niveau:** 1
- **Score:** 17%
- Levels: 1, 1, 1, 1, 1, 1, 1 · Scores: 14, 17, 17, 17, 17, 17, 14%

## Gate

- **Doel:** niveau >= 3
- **Behaald:** JA (niveau 3)

Zie `aggregate.json` voor de volledige uitkomsten per module (incl. pillar-scores).
De per-module ruwe evaluaties staan in `<module>.json`; de root-run in `root.json`.
