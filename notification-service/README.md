# notification-service

**Bounded context:** Notifications — stateless; ontvangt events via REST en verstuurt e-mail: `ExpiringItemsEmail` (verval-digest), `InviteEmail` (uitnodiging + QR), `SubmissionEmail` (admin-submissies).

- **Poort:** 8086 (intern; interne routes `/internal/emails/**` via `X-Internal-Secret`)
- **Database:** geen (stateless)
- **API-contracten:** spec §4.7
- **Dev:** SMTP → **Mailpit** (compose poort 8025 voor web-UI); productie: echte SMTP-server
- **Tests:** unit (mail-opbouw, QR-payload) — geen DB nodig

## Bouwen & testen

```powershell
.\mvnw.cmd -pl notification-service test   # vanaf repo-root
```

## Afhankelijkheden

- Mailpit (compose) of SMTP-server