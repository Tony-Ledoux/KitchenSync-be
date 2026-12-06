// E2E-check (fase 3k): issue een RS256-JWT met de DEV-private key en roep de
// inventory-endpoints aan — health, catalogus (seeds), admin (ROLE_ADMIN), intern
// (X-Internal-Secret). Vereist: compose-stack draait (docker compose up -d) en
// tools/dev-jwt-keys bestaat (node tools/generate-dev-jwt-keys.mjs).
//
// Usage (vanaf repo-root):  node tools/seed-generator/e2e-check.mjs
// Verwacht: health 200, catalog 200 met total=90, USER admin 403, ADMIN admin 200,
//           intern zonder secret 404, met secret 200.
import { readFileSync } from "node:fs";
import { createSign, createPrivateKey } from "node:crypto";

const base = process.env.E2E_BASE_URL || "http://localhost:8081";
const privPem = readFileSync("tools/dev-jwt-keys/private.pem", "utf8");
const internalSecret = process.env.INTERNAL_SHARED_SECRET || "dev-internal-secret";
const hh = "11111111-2222-3333-4444-555555555555";
const sub = "aaaaaaaa-bbbb-cccc-dddd-eeeeeeeeeeee";

function b64url(value) {
  return Buffer.from(value).toString("base64url");
}

function signToken(role) {
  const now = Math.floor(Date.now() / 1000);
  const header = b64url(JSON.stringify({ alg: "RS256", typ: "JWT" }));
  const payload = b64url(
    JSON.stringify({
      sub,
      email: "e2e@t.be",
      role,
      hh,
      hhRole: "OWNER",
      iat: now,
      exp: now + 300,
    }),
  );
  const sign = createSign("SHA256");
  sign.update(header + "." + payload);
  return header + "." + payload + "." + sign.sign(createPrivateKey(privPem)).toString("base64url");
}

let failures = 0;

async function check(label, expectedStatus, fn) {
  const { status, body } = await fn();
  const ok = status === expectedStatus;
  if (!ok) failures++;
  console.log(
    (ok ? "OK  " : "FAIL") +
      " " +
      label +
      " -> " +
      status +
      (ok ? "" : " (verwacht " + expectedStatus + ") " + String(body).slice(0, 120)),
  );
  return body;
}

const user = signToken("USER");
const admin = signToken("ADMIN");
const authed = (token) => ({ Authorization: "Bearer " + token, "X-Household-Id": hh });

await check("health", 200, () => fetch(base + "/actuator/health").then(async (r) => ({ status: r.status, body: await r.text() })));
await check("GET /api/items", 200, () => fetch(base + "/api/items", { headers: authed(user) }).then(async (r) => ({ status: r.status, body: await r.text() })));

const catalogBody = await check("GET /api/catalog/products (seeds)", 200, () =>
  fetch(base + "/api/catalog/products", { headers: authed(user) }).then(async (r) => ({ status: r.status, body: await r.text() }),
));
const total = JSON.parse(catalogBody).total;
console.log((total === 90 ? "OK  " : "FAIL") + " catalog total == 90 (was " + total + ")");
if (total !== 90) failures++;

await check("GET /admin/submissions als USER", 403, () =>
  fetch(base + "/admin/submissions", { headers: authed(user) }).then(async (r) => ({ status: r.status, body: await r.text() })),
);
await check("GET /admin/submissions als ADMIN", 200, () =>
  fetch(base + "/admin/submissions", { headers: authed(admin) }).then(async (r) => ({ status: r.status, body: await r.text() })),
);
await check("GET /internal/items zonder secret", 404, () =>
  fetch(base + "/internal/items?householdId=" + hh).then(async (r) => ({ status: r.status, body: await r.text() })),
);
await check("GET /internal/items met secret", 200, () =>
  fetch(base + "/internal/items?householdId=" + hh, { headers: { "X-Internal-Secret": internalSecret } }).then(async (r) => ({ status: r.status, body: await r.text() })),
);

console.log(failures === 0 ? "E2E: alle checks OK" : "E2E: " + failures + " checks gefaald");
process.exit(failures === 0 ? 0 : 1);
