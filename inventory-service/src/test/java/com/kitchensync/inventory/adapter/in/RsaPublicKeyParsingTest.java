package com.kitchensync.inventory.adapter.in;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.NoSuchAlgorithmException;
import java.security.interfaces.RSAPublicKey;
import java.util.Base64;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/**
 * Unit-tests voor public-key-inlezing (slice 3c): de property {@code inventory.jwt.public-key-pem}
 * accepteert twee formaten — klassieke PEM (X.509, met -----BEGIN-markers) en single-line base64
 * van DER (zo staat de sleutel in docker-compose env_file; geen multi-line waarden). Leeg/ ongeldig
 * → fail-fast met bruikbare melding (valkuil: liek crasht dan bij start, niet op de eerste
 * request).
 */
class RsaPublicKeyParsingTest {

  static KeyPair keys;

  @BeforeAll
  static void generate() throws NoSuchAlgorithmException {
    KeyPairGenerator gen = KeyPairGenerator.getInstance("RSA");
    gen.initialize(2048);
    keys = gen.generateKeyPair();
  }

  @Test
  void parsesPemForm() {
    String pem = toPem(keys.getPublic());
    RSAPublicKey parsed = SecurityConfig.parsePublicKey(pem);
    assertThat(parsed).isEqualTo(keys.getPublic());
  }

  @Test
  void parsesSingleLineBase64Der() {
    String base64 = Base64.getEncoder().encodeToString(keys.getPublic().getEncoded());
    RSAPublicKey parsed = SecurityConfig.parsePublicKey(base64);
    assertThat(parsed).isEqualTo(keys.getPublic());
  }

  @Test
  void blankKeyFailsFastWithHint() {
    assertThatThrownBy(() -> SecurityConfig.parsePublicKey("  "))
        .isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("JWT_PUBLIC_KEY_PEM");
  }

  @Test
  void garbageKeyFailsFast() {
    assertThatThrownBy(() -> SecurityConfig.parsePublicKey("dit-is-geen-sleutel"))
        .isInstanceOf(IllegalStateException.class);
  }

  private static String toPem(java.security.PublicKey key) {
    String body = Base64.getMimeEncoder(64, "\n".getBytes()).encodeToString(key.getEncoded());
    return "-----BEGIN PUBLIC KEY-----\n" + body + "\n-----END PUBLIC KEY-----\n";
  }
}
