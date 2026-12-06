package com.kitchensync.inventory.adapter.in;

import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.NoSuchAlgorithmException;
import java.security.PrivateKey;
import java.security.Signature;
import java.time.Instant;
import java.util.Base64;
import java.util.UUID;

/**
 * Test-helpers: RS256-JWT's ondertekenen met een test-keypair (patroon SecurityFilterChainTest,
 * uitgetrokken zodat catalogus-/items-tests dezelfde tokens kunnen issue'n). Claims
 * sub/email/role/hh/hhRole/iat/exp — spiegel van auth-service's JwtTokenIssuer.
 */
final class TestTokens {

  static final KeyPair KEYS = generateKeyPair();

  private TestTokens() {}

  /** Token met huishouden-claim (hh) en globalRole (USER|ADMIN). */
  static String token(String sub, String role, UUID householdId, Instant expiresAt) {
    return token(sub, role, householdId, null, expiresAt);
  }

  /** Token ZONDER hh-claim (bootstrap-patroon issueWithoutHousehold). */
  static String tokenWithoutHousehold(String sub, String role, Instant expiresAt) {
    return token(sub, role, null, null, expiresAt);
  }

  static String token(String sub, String role, UUID householdId, String hhRole, Instant expiresAt) {
    long now = Instant.now().getEpochSecond();
    StringBuilder payload =
        new StringBuilder()
            .append("{\"sub\":\"")
            .append(sub)
            .append("\",\"email\":\"")
            .append(sub)
            .append("@t.be\",\"role\":\"")
            .append(role)
            .append("\"");
    if (householdId != null) {
      payload.append(",\"hh\":\"").append(householdId).append("\"");
      payload.append(",\"hhRole\":\"").append(hhRole == null ? "OWNER" : hhRole).append("\"");
    }
    payload
        .append(",\"iat\":")
        .append(now)
        .append(",\"exp\":")
        .append(expiresAt.getEpochSecond())
        .append("}");
    String header = base64Url("{\"alg\":\"RS256\",\"typ\":\"JWT\"}");
    String body = base64Url(payload.toString());
    return header + "." + body + "." + sign(KEYS.getPrivate(), header + "." + body);
  }

  static Instant expiresIn() {
    return Instant.now().plusSeconds(300);
  }

  static String base64DerPublicKey() {
    return Base64.getEncoder().encodeToString(KEYS.getPublic().getEncoded());
  }

  private static String sign(PrivateKey key, String data) {
    try {
      Signature sig = Signature.getInstance("SHA256withRSA");
      sig.initSign(key);
      sig.update(data.getBytes(StandardCharsets.UTF_8));
      return Base64.getUrlEncoder().withoutPadding().encodeToString(sig.sign());
    } catch (GeneralSecurityException e) {
      throw new IllegalStateException("Test-signing mislukt", e);
    }
  }

  private static String base64Url(String value) {
    return Base64.getUrlEncoder()
        .withoutPadding()
        .encodeToString(value.getBytes(StandardCharsets.UTF_8));
  }

  private static KeyPair generateKeyPair() {
    try {
      KeyPairGenerator gen = KeyPairGenerator.getInstance("RSA");
      gen.initialize(2048);
      return gen.generateKeyPair();
    } catch (NoSuchAlgorithmException e) {
      throw new IllegalStateException("RSA niet beschikbaar", e);
    }
  }
}
