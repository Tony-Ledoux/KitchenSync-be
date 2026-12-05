// Agent-readiness aggregatie — KitchenSync-be
//
// Achtergrond (gebruikersbeslissing, dec 2026):
//   "De agent readiness moet per subfolder gebeuren. De root moet een aggregaat
//    van alle uitkomsten zijn; score is de mediaan daarvan."
//
// @kodus/agent-readiness eist per project een eigen manifest (pom.xml/package.json),
// dus "root = één gangbare run" meet de repo als geheel en is daardoor geen
// geldig aggregaat. Dit script:
//
//   1. draait de evaluator per module (api-gateway, auth-service, ...),
//   2. schrijft docs/readiness/<module>.json (de uitkomsten per subfolder),
//   3. berekent docs/readiness/aggregate.json:
//        - per module: niveau + gemiddelde pillar-percentage (zoals de tool ze geeft)
//        - root-niveau   = MEDIAAN van de module-niveaus
//        - root-score    = MEDIAAN van de module-percentage scores
//   4. schrijft docs/readiness/README.md (mens-leesbaar rapport).
//
// Gebruik (vanaf repo-root, met node):
//   node tools/readiness/aggregate.mjs
//
// In CI draait .github/workflows/readiness.yml dit script en bewaakt het de
// mediaan-gate (nu informational, doel L3+ in fase 6 — zie docs/ai-use.md §6).

import { execFileSync } from "node:child_process";
import { existsSync, mkdirSync, readFileSync, writeFileSync } from "node:fs";
import { dirname, join, resolve } from "node:path";
import { fileURLToPath } from "node:url";

const repoRoot = resolve(dirname(fileURLToPath(import.meta.url)), "..", "..");
const outDir = join(repoRoot, "docs", "readiness");
const MODULES = [
  "api-gateway",
  "auth-service",
  "inventory-service",
  "recipe-service",
  "menu-service",
  "shopping-list-service",
  "notification-service",
];

// Tool met --no-web: zonder die vlag hangt de dashboard-server (valkuil §8.19).
function evaluateModule(module) {
  const manifest = join(repoRoot, module, "pom.xml");
  if (!existsSync(manifest)) {
    throw new Error("Geen pom.xml gevonden voor " + module + " - module kan niet ge-evalueerd worden");
  }
  const stdout = execFileSync(
    "npx",
    ["--yes", "@kodus/agent-readiness", module, "--format", "json", "--no-color", "--no-web"],
    { cwd: repoRoot, encoding: "utf8", maxBuffer: 64 * 1024 * 1024, stdio: ["ignore", "pipe", "ignore"] },
  );
  return JSON.parse(stdout);
}

const median = (values) => {
  const sorted = [...values].sort((a, b) => a - b);
  const mid = Math.floor(sorted.length / 2);
  return sorted.length % 2 ? sorted[mid] : (sorted[mid - 1] + sorted[mid]) / 2;
};

function moduleSummary(report) {
  const score =
    Math.round(
      report.pillarScores.reduce((sum, p) => sum + p.percentage, 0) / report.pillarScores.length,
    ) || 0;
  return {
    module: report.repoName,
    level: report.levelResult.level,
    nextLevel: report.levelResult.nextLevelProgress?.nextLevel ?? null,
    score,
    pillars: report.pillarScores,
  };
}

mkdirSync(outDir, { recursive: true });

const summaries = MODULES.map((module) => {
  process.stdout.write("Evalueer " + module + "...\n");
  const report = evaluateModule(module);
  writeFileSync(join(outDir, `${module}.json`), JSON.stringify(report, null, 2));
  return moduleSummary(report);
});

const levels = summaries.map((s) => s.level);
const scores = summaries.map((s) => s.score);
const aggregate = {
  generatedAt: new Date().toISOString(),
  tool: "@kodus/agent-readiness (per module; root = mediaan van module-uitkomsten)",
  modules: summaries,
  root: {
    level: median(levels),
    score: median(scores),
    levels,
    scores,
  },
};
writeFileSync(join(outDir, "aggregate.json"), JSON.stringify(aggregate, null, 2));

// ---------- README-rapport ----------
const rows = summaries
  .map((s) => `| ${s.module} | ${s.level} | ${s.score}% |`)
  .join("\n");
writeFileSync(
  join(outDir, "README.md"),
  `# Agent-readiness — aggregaat

> Gegenereerd door \`tools/readiness/aggregate.mjs\` — **niet handmatig bewerken**.
> Policy: per subfolder evalueren; de root-score is de **mediaan** van alle module-uitkomsten
> (gebruikersbeslissing, zie het script-headercommentaar).

| Module | Niveau | Score |
|---|---|---|
${rows}

## Root (mediaan)

- **Niveau:** ${aggregate.root.level}
- **Score:** ${aggregate.root.score}%
- Levels: ${levels.join(", ")} · Scores: ${scores.join(", ")}%

Zie \`aggregate.json\` voor de volledige uitkomsten per module (incl. pillar-scores).
De per-module ruwe evaluaties staan in \`<module>.json\`.
`,
);

process.stdout.write(
  `\nKlaar. Root: niveau ${aggregate.root.level}, mediaan-score ${aggregate.root.score}%\n`,
);
