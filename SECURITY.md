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

## Bekende beperkingen (fase 1)

- De `INTERNAL_SECRET` en DB-wachtwoorden zijn dev-defaults uit `.env.example`;
  productie-deployment vereist echte secrets via omgevingsvariabelen.
- JWT-validatie op de gateway is nog niet geïmplementeerd (fase 5); tot die tijd
  is `/api/**` niet beveiligd en mag de stack uitsluitend lokaal draaien.