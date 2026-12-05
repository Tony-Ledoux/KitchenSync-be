// Generates a DEV-ONLY RSA-2048 keypair for the shared RS256 JWT setup.
//
// auth-service signs access tokens (RS256); downstream services (inventory, ...)
// verify them with the SAME public key. The keys are shared via env vars:
//   JWT_PRIVATE_KEY_PEM  -> auth-service (signing)
//   JWT_PUBLIC_KEY_PEM   -> downstream services (verification)
//
// Values are written as single-line base64 DER (PKCS#8 private / X.509 SubjectPublicKeyInfo),
// which docker-compose env_file can carry (no multi-line values). The service key
// loaders accept both PEM (with -----BEGIN markers) and this base64 form.
//
// WARNING: DEV KEYS ONLY. Never use these in production; regenerate per environment.
//
// Usage:  node tools/generate-dev-jwt-keys.mjs
// Output: tools/dev-jwt-keys/private.pem
//         tools/dev-jwt-keys/public.pem
//         tools/dev-jwt-keys/dev-jwt.env   (compose env_file for auth + inventory)

import { generateKeyPairSync, randomUUID } from "node:crypto";
import { mkdirSync, writeFileSync } from "node:fs";
import { dirname, join } from "node:path";
import { fileURLToPath } from "node:url";

const outDir = join(dirname(fileURLToPath(import.meta.url)), "dev-jwt-keys");
mkdirSync(outDir, { recursive: true });

const { publicKey, privateKey } = generateKeyPairSync("rsa", {
  modulusLength: 2048,
  publicKeyEncoding: { type: "spki", format: "pem" },
  privateKeyEncoding: { type: "pkcs8", format: "pem" },
});

const toBase64Der = (pem) =>
  pem
    .replace(/-----BEGIN [A-Z ]+-----/g, "")
    .replace(/-----END [A-Z ]+-----/g, "")
    .replace(/\s+/g, "");

const pubB64 = toBase64Der(publicKey);
const privB64 = toBase64Der(privateKey);

writeFileSync(join(outDir, "private.pem"), privateKey, "ascii");
writeFileSync(join(outDir, "public.pem"), publicKey, "ascii");
writeFileSync(
  join(outDir, "dev-jwt.env"),
  [
    "# KitchenSync DEV-ONLY JWT keys (generated " + new Date().toISOString().slice(0, 10) + ", id " + randomUUID().slice(0, 8) + ").",
    "# NEVER use in production. Regenerate: node tools/generate-dev-jwt-keys.mjs",
    "JWT_PRIVATE_KEY_PEM=" + privB64,
    "JWT_PUBLIC_KEY_PEM=" + pubB64,
    "",
  ].join("\n"),
  "ascii",
);

console.log("Wrote dev keys to " + outDir);
console.log("");
console.log("JWT_PUBLIC_KEY_PEM (paste into test application.yml default if needed):");
console.log(pubB64);
