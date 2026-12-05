# Agentic AI-gebruik — KitchenSync

> Beschrijving van hoe Agentic AI is ingezet tijdens dit project, conform de
> opdracht-eis "Beschrijving hoe je Agentic AI hebt gebruikt" (mag extern document).

---

## 1. Tooling & modellen

| Fase | Tool / Agent | Rol |
|---|---|---|
| **Ontwerp & specificatie** | OpenCode-agent (deze workspace), model via lokale LLM-router | Interactief ontwerp: requirements-analyse, domeinmodel, DDD-architectuur, API-contracten. Zie §2 |
| **Implementatie** | OpenCode-agent (build-mode) | Scaffold genereren, services uitbouwen, tests schrijven, docker-compose, CI-workflows. Zie §3 |
| **Review & debugging** | Subagent-types: `reviewer`, `debugger` | Code-review na wijzigingen; fouten diagnosticeren op basis van logs |
| **Verkenning** | Subagent-type `explore` + `grep`/`glob`/`project-rag` | Codebase oriëntatie bij bestaande code (bijv. het voorbeeld-POC) |
| **Looptijd-AI in de applicatie zelf** | OpenAI-compatibele LLM via `LLM_BASE_URL`/`LLM_API_KEY` | Optionele AI-receptgeneratie en -weekmenu; **altijd met rule-based fallback** (§5) |

---

## 2. Spec-generatie (het ontwerp van dit project)

De volledige specificatie (`docs/kitchen-sync-spec.md`) is **in een interactieve agent-sessie** tot stand gekomen. De agent (OpenCode) werkte in **Plan modus** en doorliep deze stappen:

1. **Opdracht-analyse**: de agent las de schoolopdracht, de voorbeeldrepo (`miverboven/apt-microservice-poc`) en de Agent Readiness-standaard (Kodus), en legde de eisen en scoringsschaal in kaart.
2. **Iteratief ontwerp via question-tool**: de agent stelde gerichte choices (thema, auth-aanvulling, K8s-al-of-niet, eigen inbreng, deadline, domeinmodellering, transport, engine-architectuur…). Elke keuze van de gebruiker werd verwerkt in het volgende ontwerp — het domeinmodel groeide zo organisch mee met de feedback van de gebruiker (o.a. "recepten ≠ menu-items", "DDD per bounded context", "kinderen zonder profiel", "real-time boodschappenlijst", "AI-fallback").
3. **Synthese**: de agent schreef de definitieve specificatie inclusief architectuur, DDD-context map, datamodellen, API-contracten, fallback-strategie, teststrategie, delivery en een expliciete mapping naar de opdracht-eisen.

4. **Iteratie na "vrije" observatie — admin-concept**: de gebruiker mergeerde later het ontbrekende **admin-concept** (globale catalogussen, promotie van privé-entries, rollen). De agent<-gebruiker-loop werkte ook hier weer: de agent voorstelde een scope-model (`GLOBAL | PENDING | HOUSEHOLD`), drie keuzes (admin-plaatsing, review-flow-strengheid, global-wijzigen) werden beslist via gerichte choices, en de spec (v1.1) + dit document werden bijgewerkt. De bestaande datamodellen (`household_id nullable` op recipes) waren hier het bewijs dat het fundament al klaarzat — agent en gebruiker bouwden voort op eerdere modellen i.p.v. ze te vervangen.

5. **Iteratie na "vrije" observatie — caching**: de gebruiker merkte op dat er caching (TTL 300s) zou moeten zijn om duplicate calls te vermijden, met als voorbeeld "wat mag user X uit huishouden Y zien". De agent leidde hieruit een **gelaagde cache-strategie** af (3 lagen: uitgaande client-calls, server-side catalogus, auth-household-check), verwerkte de beslissingen (lagen 1+2+3, TTL + eigen-cache-invalidatie) als §5.4 in de spec (v1.2) en in het faseplan. Opmerkelijk: de gebruiker had het over "caching" in het algemeen; de agent maakte het concreet door de plekken te benoemen waar de DDD-scheiding dwingend maakt (service-to-service calls) — en hield tegelijk de domeinlaag schoon door caching in `adapter.out` te plaatsen.

6. **Iteratie — dependency-audit & Lombok-check**: de gebruiker vroeg of de dependencies van het voorbeeld-POC nog relevant waren en waar upgrade-mogelijkheden zitten. De agent **checkte de EOL-status** (pom.xml'en + actuele support-timelines): het POC draait op Boot 3.1.x + Cloud 2022.0.4 + Java 17 + `latest`-images — allemaal EOL of non-reproduceerbaar. De agent stelde een vaste stack voor (Boot 4.1.x + Cloud 2025.1 Oakwood + Java 21 LTS). De gebruiker bracht daarna de **Lombok-zorg** van de leerkracht in ("problemen met versies boven Java 17"): de agent onderzocht dit en stelde vast dat de bekende Lombok-fouten geen "Java 17+"-problemen zijn maar compatibiliteitskwesties tussen **oude** Lombok-versies en **nieuwe** JDK's/IDE's (`NoSuchFieldError: JCImport.qualid` op JDK 21, de ECJ/VS Code-jdtls-wave van okt-2026); de actuele 1.18.48 (via Boot 4.1-BOM, JDK 17–27) elimineert ze, mits expliciete `annotationProcessorPaths`. Alles vastgelegd als §11 "Dependencies & support-strategie" (spec v1.3), inclusief de bewuste afwijzing van de POC-keuzes.

**Lessen uit de spec-fase:**

- Keuzes die de gebruiker aanlevert ("presentMemberIds per request") waren beter dan wat de agent van tevoren had verzonnen (schedule-engine) → de agent had moeten vragen in plaats van aannames te maken.
- Een feedback-lus (agent voorstel → gebruiker corrigeert → agent verwerkt) leverde een significant scherper domeinmodel dan één-shot generatie.
- **De gebruiker vulde later aan** (admin-governance én caching): de agent paste het model aan via scope-/laag-increment i.p.v. herontwerp — een goed voorbeeld van incrementele agent-sessies boven "greenfield herschrijven".
- **De gebruiker dreef de architectuur aan** ("caching TTL=300s"): een goede agent vertailt een observeerde zorg naar een concreet, gemeten ontwerp (welke lagen, welke keys, welke refresh-strategie, wat caching *niet* raakt) in plaats van "ja, caching toevoegen".
- **De agent verifieerde feiten i.p.v. aannames** (dependency-audit): de gebruiker vroeg of POC-dependencies nog relevant waren; de agent chequeerde EOL-timelines en de Lombok-geruchten van de leerkracht via web research in plaats van uit het hoofd te antwoorden — en legde de afweging (4.1.x i.p.v. 4.2.x) transparant vast in de spec. Dit is een voorbeeld van "agent as research assistant": de gebruiker gaf een zorg, de agent leverde onderbouwde feiten + een beslissing.

---

## 3. Implementatie met agents

Werkwijze per fase (uit het faseplan, zie spec §9):

1. **Context-first**: `AGENTS.md` + `docs/kitchen-sync-spec.md` + per-module README zijn de bron van waaruit de agent werkt. De agent leest de spec voordat het codeert (shift-left: geen prompts zonder context).
2. **Verticaal snijden**: per fase één afsluitbaar resultaat (service + tests + docker-image draait). De agent werkt per verticale snede in plaats van "eerst alle domeinen, dan alle adapters".
3. **Test-first binnen een snede**: de agent schrijft domein-tests vóór de implementatie (ArchUnit + unit); integration-tests (Testcontainers) vanaf de eerste feature.
4. **Review-lus**: na elke fase draait de `reviewer`-subagent (read-only) over de diff; bevindingen worden verwerkt vóór de commit. De `debugger`-subagent diagnosticeert compose-/test-fouten aan de hand van logs.
5. **Geen blinde trust**: de gebruiker reviewt elke agentsessie; gegenereerde code wordt gecommit na handmatige verificatie (`mvn verify`, docker-compose up, handmatige flows).

**Praktische afspraken ingebakken in AGENTS.md:**

- Domeinlagen-regels (ArchUnit) zijn leidend: code mag geen lagen schenden.
- Elke service draait eigen tests; geen "later testen".
- Nieuwe dependencies worden niet stilzwijgend toegevoegd; motivating in commit-boodschap.
- De LLM-client is altijd een port met stub-mogelijkheid; prompt- templates worden meegedocumenteerd.

---

## 4. Kwaliteitsgarde (agent readiness)

De repo is ingericht zodat **elke AI-agent** (deze of een andere) er effectief mee kan werken — met als doel een L3+ score op de Kodus Agent Readiness-schaal:

- `AGENTS.md` in de root: projectdoel, structuur, conventies, hoe te testen/bouwen.
- Per-module README: responsibility, poort, dependencies, testcommando's.
- `CONTRIBUTING.md` + `.editorconfig` + Spotless (formatter) → consistente stijl.
- ArchUnit-tests → machine-afdwingbare architectuur (niet alleen conventie).
- CI-gate `@kodus/agent-readiness --ci --min-level 3` → de agent bewaakt zijn eigen werkomgeving.

---

## 5. AI in het product zelf (optionele verrijking)

De applicatie zelf gebruikt een LLM (OpenAI-compatibel) voor twee features — maar **nooit als hard dependency**:

| Feature | Zonder LLM (altijd) | Met LLM (optioneel) |
|---|---|---|
| Weekmenu-generatie | Deterministische score-engine (allergiefilter, voorraad, verbruik-eerst, variatie) | LLM selecteert uit de catalogus m.b.v. context (aanwezige leden, preferenties, voorraad) |
| Recept-suggestie | `/recipes/available` — filter over bestaande catalogus | Nieuw recept genereren → catalogus |

De `LlmClient` is een **port** in de application-laag; de rule-based engine is de default backbone. `MENU_ENGINE=auto` valt bij een LLM-fout/timeout terug op rules. Dit houdt de applicatie draaivaardig zonder tokens, zonder net en zonder kosten — en is tegelijk het testbaarste ontwerp (deterministische kern, AI aan de rand).

---

## 6. Eerlijke beperkingen

- De LLM-uitvoer (weekmenu-selectie) kan van run tot run verschillen; de rule-based engine is de reproduceerbare bron van waarheid.
- gegenereerde code is altijd gecommit na menselijke review; agents zijn versnellers, geen autoren van verantwoordelijkheid.
- De AI-fallback is niet "AI-achtiger" dan rules — bewust gekozen: voorspelbaarheid wint van magie in dit domein.