# auth-service

**Bounded context:** Identity & Household — gebruikers, huishoudens, rollen (OWNER/MEMBER + global ADMIN), uitnodigingen (e-mail + QR), dependent-profielen (kinderen zonder account), preferenties/allergieën, JWT-uitgifte (RS256).

- **Poort:** 8080 (intern; publiek via gateway `/public/auth/**`, `/api/**`, `/admin/**`)
- **Database:** PostgreSQL `auth_db` (eigen credentials; alleen deze service benadert ze)
- **API-contracten:** spec §4.1 + §4.2 (admin) + §4.7 (interne API's)
- **Caching:** auth-household-check (§5.4 laag 3, TTL 300s)
- **Tests:** unit (domein) + Testcontainers PostgreSQL (fase 2)

## Bouwen & testen

```powershell
.\mvnw.cmd -pl auth-service test     # vanaf repo-root
```

## Afhankelijkheden

- PostgreSQL (compose: `postgres:18`)
- notification-service (invite-mails) — fase 5