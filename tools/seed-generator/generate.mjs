// Seed-generator (fase 3j): schrijft 80 GLOBAL catalogus-producten naar
// inventory-service/src/main/resources/seed/global-products.json.
//
// Beslissing (gebruiker, slice 3j): EEN GEGENEREERDE SET — realistische NL-supermarkt-
// producten met echte EAN-13-checkdigits (mod-10), geen externe databron → geen
// licentie-vragen. Attribution: docs/seed-attribution.md.
//
// ASCII-ONLY (valkuil AGENTS §8.20): geen accenten, geen特殊tekens, geen § in dit bestand.
// EAN-13: 12 cijfers + mod-10 checkdigit; NL-prefix 871 (realistisch).
//
// Usage:  node tools/seed-generator/generate.mjs
// Check:  node --check tools/seed-generator/generate.mjs

import { writeFileSync, mkdirSync } from "node:fs";
import { dirname, join } from "node:path";
import { fileURLToPath } from "node:url";

const outDir = join(
  dirname(fileURLToPath(import.meta.url)),
  "..",
  "..",
  "inventory-service",
  "src",
  "main",
  "resources",
  "seed",
);

// --- EAN-13 checkdigit (mod-10) ---
function checkDigit(twelve) {
  if (!/^\d{12}$/.test(twelve)) {
    throw new Error("prefix moet 12 cijfers zijn: " + twelve);
  }
  let sum = 0;
  for (let i = 0; i < 12; i++) {
    const d = Number(twelve[i]);
    sum += i % 2 === 0 ? d : d * 3;
  }
  return String((10 - (sum % 10)) % 10);
}

function ean(prefix12) {
  return prefix12 + checkDigit(prefix12);
}

// --- Productdefinities ---
// veld: [naam, categorie, beschrijving, defaultLocation,
//        storageRules [[location, dagen], ...], forbiddenLocations [location, ...]]
const PRODUCTS = [
  // Zuivel
  ["Volle melk", "Zuivel", "Verse volle melk (1 liter)", "FRIDGE", [["FRIDGE", 5]], []],
  ["Halfvolle melk", "Zuivel", "Halfvolle melk (1 liter)", "FRIDGE", [["FRIDGE", 5]], []],
  ["Karnemelk", "Zuivel", "Natuurlijke karnemelk (1 liter)", "FRIDGE", [["FRIDGE", 7]], []],
  ["Pure roomboter", "Zuivel", "Ongezouten roomboter (250 g)", "FRIDGE", [["FRIDGE", 21], ["FREEZER", 180]], []],
  ["Jong belegen kaas", "Zuivel", "Halfhard kaas (500 g)", "FRIDGE", [["FRIDGE", 28], ["FREEZER", 120]], []],
  ["Oude kaas", "Zuivel", "Volvette oude kaas (500 g)", "FRIDGE", [["FRIDGE", 28], ["FREEZER", 120]], []],
  ["Griekse yoghurt", "Zuivel", "Griekse yoghurt (500 g)", "FRIDGE", [["FRIDGE", 7]], []],
  ["Magere yoghurt", "Zuivel", "Magere yoghurt van nature (1 kg)", "FRIDGE", [["FRIDGE", 7]], []],
  ["Verse kwark", "Zuivel", "Magere kwark (500 g)", "FRIDGE", [["FRIDGE", 5]], []],
  ["Room", "Zuivel", "Halvarre room (20 cl)", "FRIDGE", [["FRIDGE", 5]], ["FREEZER"]],
  ["Slagroom", "Zuivel", "Slagroom (20 cl)", "FRIDGE", [["FRIDGE", 7]], ["FREEZER"]],
  ["Plantaardige margarine", "Zuivel", "Bakken-en smeren margarine (250 g)", "FRIDGE", [["FRIDGE", 30]], []],
  // Vlees
  ["Kipfilet", "Vlees", "Verse kipfilet (400 g)", "FRIDGE", [["FRIDGE", 3], ["FREEZER", 180]], []],
  ["Rundsvlees gehakt", "Vlees", "Frisshakt van rund (500 g)", "FRIDGE", [["FRIDGE", 2], ["FREEZER", 180]], []],
  ["Spekreepjes", "Vlees", "Gerookte spekreepjes (200 g)", "FRIDGE", [["FRIDGE", 14]], []],
  ["Kippengehaktballetjes", "Vlees", "Kippengehaktballetjes (400 g)", "FRIDGE", [["FRIDGE", 3], ["FREEZER", 180]], []],
  ["Ontbijtspek", "Vlees", "Magere ontbijtspek (200 g)", "FRIDGE", [["FRIDGE", 10]], []],
  ["Kippenvleugels", "Vlees", "Marinades kipvleugels (500 g)", "FRIDGE", [["FRIDGE", 3], ["FREEZER", 180]], []],
  ["Leverpastei", "Vlees", "Leverpastei (150 g)", "FRIDGE", [["FRIDGE", 5]], ["FREEZER"]],
  // Vis
  ["Zalmfilet", "Vis", "Vers zalmfilet zonder vel (300 g)", "FRIDGE", [["FRIDGE", 2], ["FREEZER", 90]], []],
  ["Kabeljauwfilet", "Vis", "Vers kabeljauwfilet (350 g)", "FRIDGE", [["FRIDGE", 2], ["FREEZER", 90]], []],
  ["Garnalen", "Vis", "Gekookte garnalen (200 g)", "FRIDGE", [["FRIDGE", 2], ["FREEZER", 90]], []],
  ["Gerookte zalm", "Vis", "Dunne zalmplakken (100 g)", "FRIDGE", [["FRIDGE", 5]], []],
  ["Biefstuk rund", "Vlees", "Mager rundvlees biefstuk (300 g)", "FRIDGE", [["FRIDGE", 3], ["FREEZER", 180]], []],
  // Groente
  ["Tomaten", "Groente", "Tomaten op steel (500 g)", "PANTRY", [["PANTRY", 7], ["FRIDGE", 10]], ["FREEZER"]],
  ["Komkommer", "Groente", "Snackkomkommer (300 g)", "PANTRY", [["PANTRY", 7], ["FRIDGE", 10]], ["FREEZER"]],
  ["Paprika", "Groente", "Kleuren paprika mix (500 g)", "FRIDGE", [["FRIDGE", 7]], ["FREEZER"]],
  ["Wortelen", "Groente", "Pelwortelen (1 kg)", "PANTRY", [["PANTRY", 14]], ["FREEZER"]],
  ["Broccoli", "Groente", "Vers broccoli (400 g)", "FRIDGE", [["FRIDGE", 5], ["FREEZER", 240]], []],
  ["Spinazie", "Groente", "Bladspinazie (300 g)", "FRIDGE", [["FRIDGE", 4], ["FREEZER", 180]], []],
  ["Uien", "Groente", "Gele uien (1 kg)", "PANTRY", [["PANTRY", 30]], ["FREEZER"]],
  ["Aardappelen", "Groente", "Vastkokende aardappelen (1.5 kg)", "PANTRY", [["PANTRY", 21]], ["FREEZER"]],
  ["Prei", "Groente", "Jonge prei (500 g)", "FRIDGE", [["FRIDGE", 7]], []],
  ["Champignons", "Groente", "Witte champignons (250 g)", "FRIDGE", [["FRIDGE", 5]], ["FREEZER"]],
  ["Courgette", "Groente", "Groene courgette (500 g)", "FRIDGE", [["FRIDGE", 7]], ["FREEZER"]],
  // Fruit
  ["Bananen", "Fruit", "Rijpe bananen (1 kg)", "PANTRY", [["PANTRY", 5]], ["FRIDGE", "FREEZER"]],
  ["Appels", "Fruit", "Goud appelen (1 kg)", "PANTRY", [["PANTRY", 10], ["FRIDGE", 14]], []],
  ["Peren", "Fruit", "Conference peren (1 kg)", "PANTRY", [["PANTRY", 7], ["FRIDGE", 10]], []],
  ["Aardbeien", "Fruit", "Aardbeien (400 g)", "FRIDGE", [["FRIDGE", 3], ["FREEZER", 180]], []],
  ["Druiven", "Fruit", "Zonderpit druiven (500 g)", "FRIDGE", [["FRIDGE", 5]], []],
  ["Sinaasappels", "Fruit", "Sinaasappels (1 kg)", "PANTRY", [["PANTRY", 10]], []],
  ["Citroen", "Fruit", "Onbehandelde citroen (4 stuks)", "PANTRY", [["PANTRY", 14]], ["FREEZER"]],
  // Brood & banket
  ["Volkoren brood", "Brood", "Volkoren tarwebrood (500 g)", "PANTRY", [["PANTRY", 4]], ["FREEZER"]],
  ["Wit brood", "Brood", "Zach wit brood (500 g)", "PANTRY", [["PANTRY", 3]], ["FREEZER"]],
  ["Croissant", "Brood", "Botercroissant (2 stuks)", "PANTRY", [["PANTRY", 2]], ["FREEZER"]],
  ["Paneer", "Brood", "Vers paneer (400 g)", "PANTRY", [["PANTRY", 3]], ["FRIDGE", "FREEZER"]],
  ["Speculaas", "Brood", "Speculaas koek (200 g)", "PANTRY", [["PANTRY", 90]], ["FRIDGE", "FREEZER"]],
  ["Toastbrood", "Brood", "Zach toastbrood (500 g)", "PANTRY", [["PANTRY", 4]], ["FREEZER"]],
  // Dranken
  ["Appelsap", "Dranken", "Pure appelsap van nature (1 liter)", "PANTRY", [["PANTRY", 14], ["FRIDGE", 21]], ["FREEZER"]],
  ["Sinaasappelsap", "Dranken", "Sinaasappelsap met vruchtvlees (1 liter)", "PANTRY", [["PANTRY", 10], ["FRIDGE", 14]], ["FREEZER"]],
  ["Koolzuurwater", "Dranken", "Koolzuurwater (1.5 liter)", "PANTRY", [["PANTRY", 180]], []],
  ["Cola", "Dranken", "Cola frisdrank (1.5 liter)", "PANTRY", [["PANTRY", 120], ["FRIDGE", 120]], ["FREEZER"]],
  ["Thee", "Dranken", "Zwarte thee (40 filterbusjes)", "PANTRY", [["PANTRY", 365]], ["FRIDGE", "FREEZER"]],
  ["Koffie", "Dranken", "Gemalen koffie (250 g)", "PANTRY", [["PANTRY", 180]], ["FRIDGE", "FREEZER"]],
  ["Pilsener", "Dranken", "Pilsener bier (6x33 cl)", "PANTRY", [["PANTRY", 120], ["FRIDGE", 120]], ["FREEZER"]],
  ["Rode wijn", "Dranken", "Rode tafelwijn (75 cl)", "PANTRY", [["PANTRY", 730]], ["FRIDGE", "FREEZER"]],
  // Conserven & droogwaren
  ["Tomatenpuree", "Conserven", "Tomatenpuree blik (400 g)", "PANTRY", [["PANTRY", 365]], ["FRIDGE", "FREEZER"]],
  ["Kropbonen", "Conserven", "Kropbonen blik (400 g)", "PANTRY", [["PANTRY", 365]], ["FRIDGE", "FREEZER"]],
  ["Suikermaïs", "Conserven", "Suikermaïs blik (340 g)", "PANTRY", [["PANTRY", 365]], ["FRIDGE", "FREEZER"]],
  ["Tonijn", "Conserven", "Tonijn in water blik (160 g)", "PANTRY", [["PANTRY", 540]], ["FRIDGE", "FREEZER"]],
  ["Spaghetti", "Droogwaren", "Spaghetti no. 5 (500 g)", "PANTRY", [["PANTRY", 540]], ["FRIDGE", "FREEZER"]],
  ["Jasmijnrijst", "Droogwaren", "Jasmijnrijst (1 kg)", "PANTRY", [["PANTRY", 540]], ["FRIDGE", "FREEZER"]],
  ["Tarwemeel", "Droogwaren", "Tarwemeel type 40 (1 kg)", "PANTRY", [["PANTRY", 240]], ["FRIDGE", "FREEZER"]],
  ["Kristalsuiker", "Droogwaren", "Kristalsuiker (1 kg)", "PANTRY", [["PANTRY", 720]], ["FRIDGE", "FREEZER"]],
  ["Fijnzout", "Droogwaren", "Fijnzout (500 g)", "PANTRY", [["PANTRY", 720]], ["FRIDGE", "FREEZER"]],
  ["Olijfolie", "Droogwaren", "Extra vierge olijfolie (75 cl)", "PANTRY", [["PANTRY", 365]], ["FRIDGE", "FREEZER"]],
  ["Ciderazijn", "Droogwaren", "Ciderazijn (50 cl)", "PANTRY", [["PANTRY", 540]], ["FRIDGE", "FREEZER"]],
  ["Honing", "Droogwaren", "Landelijke honing (500 g)", "PANTRY", [["PANTRY", 720]], ["FRIDGE", "FREEZER"]],
  ["Pindakaas", "Droogwaren", "Pindakaas met stukjes (400 g)", "PANTRY", [["PANTRY", 180]], ["FRIDGE", "FREEZER"]],
  // Snacks
  ["Crackers", "Snacks", "Zoutarme crackers (200 g)", "PANTRY", [["PANTRY", 120]], ["FRIDGE", "FREEZER"]],
  ["Aardappelchips", "Snacks", "Zoutarme aardappelchips (150 g)", "PANTRY", [["PANTRY", 60]], ["FRIDGE", "FREEZER"]],
  ["Notenmix", "Snacks", "Geroosterde notenmix (200 g)", "PANTRY", [["PANTRY", 90]], ["FRIDGE", "FREEZER"]],
  ["Pure chocolate", "Snacks", "Pure dark chocolate (100 g)", "PANTRY", [["PANTRY", 240]], ["FRIDGE"]],
  // Bevroren
  ["Diepvriespitapasta", "Bevroren", "Diepvriespitapasta (450 g)", "FREEZER", [["FREEZER", 180]], []],
  ["Diepvriessuikererwten", "Bevroren", "Diepvriessuikererwten (500 g)", "FREEZER", [["FREEZER", 240]], []],
  ["Diepvriesbosbessen", "Bevroren", "Diepvriesbosbessen (500 g)", "FREEZER", [["FREEZER", 300]], []],
  ["Vanille-ijs", "Bevroren", "Vanille-ijs (1 liter)", "FREEZER", [["FREEZER", 180]], []],
  // Sauzen & kruiden
  ["Pizzasaus", "Sauzen", "Basissaus pizza (500 g)", "PANTRY", [["PANTRY", 365], ["FRIDGE", 365]], ["FREEZER"]],
  ["Mayonaise", "Sauzen", "Mayonaise (50 cl)", "PANTRY", [["PANTRY", 120], ["FRIDGE", 120]], ["FREEZER"]],
  ["Sojasaus", "Sauzen", "Natuurlijke sojasaus (25 cl)", "PANTRY", [["PANTRY", 365]], ["FRIDGE", "FREEZER"]],
  ["Grove mosterd", "Sauzen", "Grove mosterd (20 cl)", "PANTRY", [["PANTRY", 240]], ["FRIDGE", "FREEZER"]],
  ["Provencaalse kruiden", "Kruiden", "Provencaalse kruidenmix (20 g)", "PANTRY", [["PANTRY", 365]], ["FRIDGE", "FREEZER"]],
  ["Speculaaskruiden", "Kruiden", "Speculaaskruiden (15 g)", "PANTRY", [["PANTRY", 365]], ["FRIDGE", "FREEZER"]],
  // Eieren & ontbijt
  ["Eieren", "Eieren", "Losse eieren MA (6 stuks)", "FRIDGE", [["FRIDGE", 21]], ["FREEZER"]],
  ["Vloeibaar eiproduct", "Eieren", "Vloeibaar eiproduct (25 cl)", "FRIDGE", [["FRIDGE", 5]], ["FREEZER"]],
  ["Havermout", "Ontbijt", "Stoomvasthavermout (500 g)", "PANTRY", [["PANTRY", 240]], ["FRIDGE", "FREEZER"]],
  ["Notengranola", "Ontbijt", "Notengranola met noten (400 g)", "PANTRY", [["PANTRY", 180]], ["FRIDGE", "FREEZER"]],
  ["Ontbijtrepjes", "Ontbijt", "Volkoren ontbijtrepjes (6 stuks)", "PANTRY", [["PANTRY", 90]], ["FRIDGE", "FREEZER"]],
  ["Hagelslag", "Ontbijt", "Hagelslag melkchocolade (150 g)", "PANTRY", [["PANTRY", 180]], ["FRIDGE"]],
  ["Tarwe-ontbijtvlokken", "Ontbijt", "Tarwe-ontbijtvlokken (500 g)", "PANTRY", [["PANTRY", 240]], ["FRIDGE", "FREEZER"]],
];

// Prefix-reeks: 871 = NL (realistisch), oplopend per product; checkdigit wordt computed.
const PREFIX_BASE = 871000000000;

// Allergenen per product (V2, docs/open-questions-fase4-5.md): vrije lowercase-strings
// (idempotent tag-patroon; recipe/menu-filtert erop). afgeleid uit de productnaam —
// deterministisch en leesbaar in de diff.
function allergensFor(name) {
  const n = name.toLowerCase();
  const a = [];
  if (/melk|kaas|yoghurt|kwark|room|crème|ij/i.test(n)) a.push("melk");
  if (/eier/i.test(n)) a.push("eieren");
  if (/tarwe|spaghetti|paneer|brood|croissant|speculaas|crackers|meel|ontbijtvlokken|havermout/i.test(n))
    a.push("gluten");
  if (/pinda/i.test(n)) a.push("pinda");
  if (/noten|granola|notenmix/i.test(n)) a.push("noten");
  if (/zalm|kabeljauw|garnalen|tonijn/i.test(n)) a.push("vis");
  if (/sojasaus/i.test(n)) a.push("soja");
  if (/mosterd/i.test(n)) a.push("mosterd");
  return [...new Set(a)];
}

const out = PRODUCTS.map(([name, category, description, defaultLocation, rules, forbidden], i) => {
  const prefix = String(PREFIX_BASE + i).padStart(12, "0");
  return {
    ean13: ean(prefix),
    name: name.trim(),
    category,
    description,
    defaultLocation,
    storageRules: rules.map(([location, days]) => ({ location, shelfLifeDays: days })),
    forbiddenLocations: forbidden,
    allergens: allergensFor(name),
  };
});

// Sanity: uniek + 13 cijfers + geldige checkdigit + defaultLocation niet verboden.
const seen = new Set();
for (const p of out) {
  if (!/^\d{13}$/.test(p.ean13)) throw new Error("EAN niet 13 cijfers: " + p.ean13);
  if (p.ean13.slice(0, 12) + checkDigit(p.ean13.slice(0, 12)) !== p.ean13) {
    throw new Error("checkdigit klopt niet: " + p.ean13);
  }
  if (seen.has(p.ean13)) throw new Error("dubbele EAN: " + p.ean13);
  seen.add(p.ean13);
  if (p.forbiddenLocations.includes(p.defaultLocation)) {
    throw new Error("defaultLocation in forbiddenLocations: " + p.name);
  }
  if (p.storageRules.length === 0) {
    throw new Error("geen storageRules: " + p.name);
  }
}

mkdirSync(outDir, { recursive: true });
const outPath = join(outDir, "global-products.json");
writeFileSync(outPath, JSON.stringify(out, null, 2) + "\n", "ascii");
console.log("Geschreven: " + outPath + " (" + out.length + " producten)");
