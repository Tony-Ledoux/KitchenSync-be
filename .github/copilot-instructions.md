# AI context (agent-readiness: ai-context)

**Lees eerst [`AGENTS.md`](../AGENTS.md)** — dat is de bron van waarheid voor dit project:
doel, architectuur, DDD-regels, conventies, valkuilen (§8) en de fase-afsluiting-checklist (§10).

Kernregels voor elke agent:

1. **Context-first**: AGENTS.md + de relevante sectie van `docs/kitchen-sync-spec.md` vóórdat je codeert.
2. **Test-first binnen een verticale snede**: domein-tests (pure JUnit) vóór implementatie; Testcontainers vanaf de eerste feature.
3. **Eén fase/slice = één afsluitbaar resultaat**: `mvnw verify` groen vóór commit (tests + ArchUnit + spotless).
4. **VERPLICHT**: `docs/ai-use.md` + `AGENTS.md` §8 (nieuwe valkuilen) vóór de fase-commit (§5.6).
5. **Geen blinde trust op eigen output**: nieuwe dependencies niet stilzwijgend (motivering in de commit); Lombok/Boot/Gateway-versions volgen de BOM.

Stack: Spring Boot 4.1.x, Spring Cloud 2025.1, Java 21, Maven-wrapper (`mvnw.cmd`), Docker Compose.
Poort-conflict, JAVA_HOME, PowerShell-5.1 en Boot-4-valkuilen: AGENTS.md §8 — niet opnieuw ontdekken.
