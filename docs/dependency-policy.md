# Dependency-update automation

Dependabot kijkt wekelijks naar verouderde dependencies en opent PR's.
Configuratie: zie `.github/dependabot.yml`.

Beleid (spec §11.3):

- **Kwartaal-review**: `./mvnw versions:display-dependency-updates`
- **Stack-bumps** (Boot/Cloud/Java) gebeuren bewust en handmatig, nooit via
  Dependabot-PR alleen — volg de Spring support-mapping (spec §11.1).
- **Lombok**: altijd via de Boot-BOM; nooit handmatig pinnen (AGENTS.md §6).