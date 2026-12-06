// Seed-generator (fase 4j): schrijft 25 GLOBAL recepten naar
// recipe-service/src/main/resources/seed/global-recipes.json.
//
// Beslissing (gebruiker, slice 3j-precedent + default V6
// docs/open-questions-fase4-5.md): EEN GEGENEREERDE SET — geen TheMealDB (licentie-/
// gebruiksvoorbehouden vermeden, idem producten). Recepten verwijzen naar EAN's uit
// de product-seed (global-products.json) — RecipeIngredient eist 13 cijfers en de
// available-scoring / allergeen-filter werken op die EAN's.
//
// ASCII-ONLY (valkuil AGENTS §8.20): geen accenten, geen spec-tekens in dit bestand.
//
// Usage:  node tools/seed-generator/generate-recipes.mjs
// Check:  node --check tools/seed-generator/generate-recipes.mjs

import { readFileSync, writeFileSync, mkdirSync } from "node:fs";
import { dirname, join } from "node:path";
import { fileURLToPath } from "node:url";

const root = join(dirname(fileURLToPath(import.meta.url)), "..", "..");
const productsPath = join(
  root,
  "inventory-service",
  "src",
  "main",
  "resources",
  "seed",
  "global-products.json",
);
const outDir = join(root, "recipe-service", "src", "main", "resources", "seed");
const outPath = join(outDir, "global-recipes.json");

// --- Product-naam -> EAN (uit de bestaande product-seed) ---
const products = JSON.parse(readFileSync(productsPath, "utf8"));
const eanByName = new Map();
for (const p of products) {
  eanByName.set(p.name.trim().toLowerCase(), p.ean13);
}

function ean(name) {
  const e = eanByName.get(name.trim().toLowerCase());
  if (!e) throw new Error("product niet gevonden in global-products.json: " + name);
  return e;
}

// --- Receptdefinities ---
// veld: [naam, beschrijving, porties, tags, ingredienten [[productnaam, hoeveelheid, eenheid], ...]]
// (naam/qty/eenheid zijn leerzaam; de EAN's worden opgelost via de product-seed)
const RECIPES = [
  [
    "Spaghetti Bolognese",
    "Klassieke spaghetti met rundsvleessaus",
    4,
    ["DINER", "PASTA"],
    [
      ["Spaghetti", 500, "g"],
      ["Rundsvlees gehakt", 500, "g"],
      ["Tomaten", 400, "g"],
      ["Uien", 1, "stuks"],
      ["Tomatenpuree", 200, "g"],
    ],
  ],
  [
    "Pannenkoeken",
    "Dunne Nederlandse pannenkoeken",
    4,
    ["DESSERT", "KIDS"],
    [
      ["Tarwemeel", 250, "g"],
      ["Eieren", 3, "stuks"],
      ["Volle melk", 500, "ml"],
      ["Kristalsuiker", 1, "el"],
    ],
  ],
  [
    "Geblancheerderijstmetgroenten",
    "Jasmijnrijst met groentes en sojasaus",
    4,
    ["DINER", "VEGETARIAN"],
    [
      ["Jasmijnrijst", 300, "g"],
      ["Paprika", 2, "stuks"],
      ["Broccoli", 300, "g"],
      ["Sojasaus", 5, "el"],
    ],
  ],
  [
    "Kipcurrymetrijst",
    "Milde kipcurry met jasmijnrijst",
    4,
    ["DINER"],
    [
      ["Kipfilet", 500, "g"],
      ["Jasmijnrijst", 300, "g"],
      ["Kropbonen", 400, "g"],
      ["Uien", 1, "stuks"],
    ],
  ],
  [
    "Tomatensoep",
    "Romige tomatensoep met croutons",
    4,
    ["SOEP", "VEGETARIAN"],
    [
      ["Tomaten", 800, "g"],
      ["Tomatenpuree", 200, "g"],
      ["Room", 20, "cl"],
      ["Wit brood", 4, "sneden"],
    ],
  ],
  [
    "Erwtensoep",
    "Dikkomende soep met suikererwten",
    4,
    ["SOEP"],
    [
      ["Diepvriessuikererwten", 500, "g"],
      ["Aardappelen", 300, "g"],
      ["Prei", 1, "stuks"],
    ],
  ],
  [
    "Ovenschotelmetaardappelen",
    "Kartoffelschotel met gehaktballetjes",
    4,
    ["DINER"],
    [
      ["Aardappelen", 800, "g"],
      ["Kippengehaktballetjes", 400, "g"],
      ["Jong belegen kaas", 100, "g"],
      ["Room", 20, "cl"],
    ],
  ],
  [
    "Zalmmetgroentjes",
    "Ovenzeeuwse zalm met groenten",
    2,
    ["DINER", "VISSERij"],
    [
      ["Zalmfilet", 400, "g"],
      ["Broccoli", 200, "g"],
      ["Courgette", 1, "stuks"],
      ["Citroen", 0.5, "stuks"],
    ],
  ],
  [
    "Groentepasta",
    "Pasta met groenten en knoflook",
    4,
    ["PASTA", "VEGETARIAN"],
    [
      ["Spaghetti", 400, "g"],
      ["Courgette", 1, "stuks"],
      ["Paprika", 2, "stuks"],
      ["Tomaten", 300, "g"],
    ],
  ],
  [
    "Rijstmetgroenten",
    "Wokrijst met veel groenten",
    4,
    ["DINER", "VEGETARIAN"],
    [
      ["Jasmijnrijst", 300, "g"],
      ["Paprika", 2, "stuks"],
      ["Wortelen", 200, "g"],
      ["Sojasaus", 5, "el"],
    ],
  ],
  [
    "Kaasplaatje",
    "Kaas, noten en fruit bij de wijn",
    4,
    ["SNACK"],
    [
      ["Oude kaas", 200, "g"],
      ["Notenmix", 100, "g"],
      ["Druiven", 200, "g"],
      ["Rode wijn", 1, "fles"],
    ],
  ],
  [
    "havermoutmetbessen",
    "Warme havermout met diepvriesbosbessen",
    2,
    ["ONTBIJT", "VEGETARIAN"],
    [
      ["Havermout", 100, "g"],
      ["Diepvriesbosbessen", 150, "g"],
      ["Volle melk", 300, "ml"],
    ],
  ],
  [
    "Roerbakmetkip",
    "Kipfilet met groenten en rijst",
    4,
    ["DINER"],
    [
      ["Kipfilet", 400, "g"],
      ["Paprika", 2, "stuks"],
      ["Jasmijnrijst", 300, "g"],
      ["Sojasaus", 5, "el"],
    ],
  ],
  [
    "Tonijnsalade",
    "Salade met tonijn, ei en komkommer",
    2,
    ["SALADE"],
    [
      ["Tonijn", 1, "blik"],
      ["Eieren", 2, "stuks"],
      ["Komkommer", 1, "stuks"],
      ["Mayonaise", 4, "el"],
    ],
  ],
  [
    "Pizzaselbstmaken",
    "Pizza deeg met pizzasaus en belegen kaas",
    4,
    ["DINER", "KIDS"],
    [
      ["Tarwemeel", 500, "g"],
      ["Pizzasaus", 400, "g"],
      ["Jong belegen kaas", 200, "g"],
      ["Eieren", 1, "stuks"],
    ],
  ],
  [
    "Wortelsoep",
    "Lichte soep van pelwortelen",
    4,
    ["SOEP", "VEGETARIAN"],
    [
      ["Wortelen", 600, "g"],
      ["Uien", 1, "stuks"],
      ["Tomatenpuree", 100, "g"],
    ],
  ],
  [
    "Spaghmetomatoesenknoflook",
    "Snelle pasta met tomatensaus en olijfolie",
    2,
    ["PASTA", "VEGETARIAN"],
    [
      ["Spaghetti", 250, "g"],
      ["Tomatenpuree", 200, "g"],
      ["Olijfolie", 3, "el"],
    ],
  ],
  [
    "Biefstujmetaardappletjes",
    "Rundvlees met gekookte aardappeltjes en boter",
    2,
    ["DINER"],
    [
      ["Biefstuk rund", 400, "g"],
      ["Aardappelen", 500, "g"],
      ["Pure roomboter", 30, "g"],
    ],
  ],
  [
    "Kabeljauwmetspinazie",
    "Witte vis op bed van spinazie",
    2,
    ["DINER", "VISSERij"],
    [
      ["Kabeljauwfilet", 350, "g"],
      ["Spinazie", 300, "g"],
      ["Olijfolie", 2, "el"],
    ],
  ],
  [
    "Notengranolapure",
    "Granola met yoghurt en bessen",
    2,
    ["ONTBIJT"],
    [
      ["Notengranola", 100, "g"],
      ["Griekse yoghurt", 200, "g"],
      ["Diepvriesbosbessen", 100, "g"],
    ],
  ],
  [
    "Eiersalade",
    "Klassieke eiersalade met komkommer",
    2,
    ["SALADE", "KIDS"],
    [
      ["Eieren", 4, "stuks"],
      ["Komkommer", 0.5, "stuks"],
      ["Mayonaise", 4, "el"],
    ],
  ],
  [
    "Aardappelpuree",
    "Romige puree met boter",
    4,
    ["BIJGERECHT", "VEGETARIAN"],
    [
      ["Aardappelen", 1000, "g"],
      ["Pure roomboter", 50, "g"],
      ["Volle melk", 200, "ml"],
    ],
  ],
  [
    "Soepmetkropbonen",
    "Simpele soep met kropbonen en wortelen",
    4,
    ["SOEP", "VEGETARIAN"],
    [
      ["Kropbonen", 400, "g"],
      ["Wortelen", 200, "g"],
      ["Tomatenpuree", 100, "g"],
    ],
  ],
  [
    "Croissantmeteierham",
    "Ontbijtje met croissant, ei en ontbijtspek",
    2,
    ["ONTBIJT"],
    [
      ["Croissant", 2, "stuks"],
      ["Eieren", 2, "stuks"],
      ["Ontbijtspek", 100, "g"],
    ],
  ],
  [
    "Yoghurtmetfruitsalade",
    "Lichte nagerechtsalade met yoghurt en fruit",
    4,
    ["DESSERT", "KIDS"],
    [
      ["Griekse yoghurt", 500, "g"],
      ["Aardbeien", 300, "g"],
      ["Bananen", 2, "stuks"],
      ["Honing", 3, "el"],
    ],
  ],
];

// --- Sanity + output ---
const out = RECIPES.map(([name, description, servings, tags, ingredients]) => ({
  name: name.trim(),
  description,
  servings,
  tags,
  ingredients: ingredients.map(([productName, quantity, unit]) => ({
    productEan13: ean(productName),
    quantity,
    unit,
  })),
}));

// Sanity: uniek + servings >= 1 + minstens 1 ingredient + geen dubbele EAN per recept.
const seen = new Set();
for (const r of out) {
  if (seen.has(r.name)) throw new Error("dubbele receptnaam: " + r.name);
  seen.add(r.name);
  if (r.servings < 1) throw new Error("servings < 1: " + r.name);
  if (r.ingredients.length === 0) throw new Error("geen ingredienten: " + r.name);
  const eans = r.ingredients.map((i) => i.productEan13);
  if (new Set(eans).size !== eans.length) {
    throw new Error("dubbele EAN in recept: " + r.name);
  }
}

mkdirSync(outDir, { recursive: true });
writeFileSync(outPath, JSON.stringify(out, null, 2) + "\n", "ascii");
console.log("Geschreven: " + outPath + " (" + out.length + " recepten)");
