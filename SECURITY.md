# Security Policy

## Reporting a vulnerability

Report security issues **niet** via publieke GitHub-issues. Stuur een e-mail naar
`security@kitchensync.local` (dev-placeholder — vervangen bij productie) met:

- Beschrijving van het probleem en mogelijke impact
- Reproductiestappen of een proof-of-concept
- Mogelijke mitigatie (indien van toepassing)

We streven naar een eerste reactie binnen 5 werkdagen.

## Scope

Deze policy geldt voor alle code in deze repository: de API-gateway, de
microservices (auth, inventory, recipe, menu, shopping-list, notification),
de docker-compose-configuratie en de seed-data-tooling.

## Out of scope

- Dependencies met een CVE die pas in een unsupported versie optreedt
  (zie spec §11 voor de support-strategie).
- Social-engineering.

## Beveiligingsmodel (fase 5+, samengevat)

- **JWT-trust (hybride gateway-model, spec §10)**: alleen de api-gateway valideert het
  RS256-access-token (signatuur + expiry) en injecteert de claims als headers
  (`X-User-Id`, `X-Household-Id`, `X-Role`) + `X-Gateway-Secret`. Inkomende
  identiteits-headers van externe requests worden altijd gestript (spoofing-dicht).
  Services trusten headers + secret-guard en decoderen zelf geen JWT.
- **Interne API's** (`/internal/**`): service-to-service via `X-Internal-Secret`;
  fail-closed (secret ontbreekt/verkeerd → 404).
- **Rate limiting**: in-memory token buckets per IP op de gateway (100/min `/api/**`,
  10/min `/auth/login`, 30/min `/admin/**`).
- **Poorten**: alleen de gateway (8084) is op de host zichtbaar; services + DB's binden
  op `127.0.0.1` (compose).
- Volledige review + rest-risico's: [`docs/project-doc.md`](docs/project-doc.md#3-security-review--fase-6-dec-2026).

## Bekende beperkingen (dev-stack)

- De shared secrets (`GATEWAY_SHARED_SECRET`, `INTERNAL_SHARED_SECRET`) en DB-wachtwoorden
  zijn dev-defaults uit compose/`.env.example`; productie-deployment vereist echte secrets
  via omgevingsvariabelen of een secret-store.
- Het dev-JWT-keypair (`tools/dev-jwt-keys/`) is niet gecommit (`.gitignore`: `*.pem`,
  `*.env`); gegenereerd met `node tools/generate-dev-jwt-keys.mjs`. NOOIT in prod gebruiken.
- Containers draaien als root (dev-keuze; productie: non-root USER + read-only FS).
- Rate-limit-buckets zijn per gateway-instantie (schalen >1 instantie vereist Redis).
