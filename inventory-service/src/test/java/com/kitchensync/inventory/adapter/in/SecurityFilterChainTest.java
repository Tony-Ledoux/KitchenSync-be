package com.kitchensync.inventory.adapter.in;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.NoSuchAlgorithmException;
import java.security.PrivateKey;
import java.security.PublicKey;
import java.security.Signature;
import java.time.Instant;
import java.util.Base64;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.resttestclient.autoconfigure.AutoConfigureRestTestClient;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpStatus;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.client.RestTestClient;
import org.testcontainers.containers.MongoDBContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.utility.DockerImageName;

/**
 * Slice 3c — security-laag op de draaiende app (spec §4.7): RS256-decode met de gedeelde public-key
 * (JWT_PUBLIC_KEY_PEM), role-claim → ROLE_-authorities (/admin/** → 403 voor USER), en
 * X-Household-Id ↔ hh-claim validatie op /api/** (400 bij ontbreekt/ongeldig, 403 bij mismatch). Er
 * zijn nog geen controllers (slice 3d/3e): "door de security-laag" uitgedrukt als 404, "erachter
 * geblokkerd" als 400/401/403.
 *
 * <p>Tokens worden hier zelf ondertekend (RS256, handmatige JWS-building zoals auth-service's
 * JwtTokenIssuer) — inventory decodeert met een eigen test-keypair dat via {@code
 * inventory.jwt.public-key-pem} wordt ingeplant.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@AutoConfigureRestTestClient
@Testcontainers
class SecurityFilterChainTest {

  @Container
  @SuppressWarnings("resource")
  static final MongoDBContainer MONGO = new MongoDBContainer(DockerImageName.parse("mongo:8.0"));

  /** Keypair waarvan inventory de public key expected (decode-key). */
  static final KeyPair ISSUER_KEYS = generateKeyPair();

  /** vreemde keypair: tokens hiermee zijn "verkeerde issuer" → 401. */
  static final KeyPair FOREIGN_KEYS = generateKeyPair();

  static final UUID HH_A = UUID.randomUUID();
  static final UUID HH_B = UUID.randomUUID();

  @DynamicPropertySource
  static void properties(DynamicPropertyRegistry registry) {
    registry.add("spring.data.mongodb.uri", MONGO::getReplicaSetUrl);
    registry.add("inventory.jwt.public-key-pem", () -> base64Der(ISSUER_KEYS.getPublic()));
  }

  @Autowired private RestTestClient restTestClient;

  // --- JWT-checks (geen geldige token → 401) ---

  @Test
  void apiWithoutTokenIs401() {
    restTestClient.get().uri("/api/items").exchange().expectStatus().isUnauthorized();
  }

  @Test
  void expiredTokenIs401() {
    String token = issueToken(ISSUER_KEYS, "u-1", "USER", HH_A, Instant.now().minusSeconds(60));
    restTestClient
        .get()
        .uri("/api/items")
        .header("Authorization", "Bearer " + token)
        .header("X-Household-Id", HH_A.toString())
        .exchange()
        .expectStatus()
        .isUnauthorized();
  }

  @Test
  void tokenFromForeignIssuerIs401() {
    String token = issueToken(FOREIGN_KEYS, "u-1", "USER", HH_A, Instant.now().plusSeconds(300));
    restTestClient
        .get()
        .uri("/api/items")
        .header("Authorization", "Bearer " + token)
        .header("X-Household-Id", HH_A.toString())
        .exchange()
        .expectStatus()
        .isUnauthorized();
  }

  // --- X-Household-Id ↔ hh-claim (spec §4.7: gevalideerd tegen de token-claims) ---

  @Test
  void missingHouseholdHeaderIs400() {
    String token = issueToken(ISSUER_KEYS, "u-1", "USER", HH_A, expiresIn());
    String body =
        restTestClient
            .get()
            .uri("/api/items")
            .header("Authorization", "Bearer " + token)
            .exchange()
            .expectStatus()
            .isEqualTo(HttpStatus.BAD_REQUEST)
            .returnResult(String.class)
            .getResponseBody();
    assertThat(body).contains("\"code\":\"household-context-required\"");
  }

  @Test
  void malformedHouseholdHeaderIs400() {
    String token = issueToken(ISSUER_KEYS, "u-1", "USER", HH_A, expiresIn());
    String body =
        restTestClient
            .get()
            .uri("/api/items")
            .header("Authorization", "Bearer " + token)
            .header("X-Household-Id", "geen-uuid")
            .exchange()
            .expectStatus()
            .isEqualTo(HttpStatus.BAD_REQUEST)
            .returnResult(String.class)
            .getResponseBody();
    assertThat(body).contains("\"code\":\"household-context-invalid\"");
  }

  @Test
  void foreignHouseholdIs403() {
    String token = issueToken(ISSUER_KEYS, "u-1", "USER", HH_A, expiresIn());
    String body =
        restTestClient
            .get()
            .uri("/api/items")
            .header("Authorization", "Bearer " + token)
            .header("X-Household-Id", HH_B.toString())
            .exchange()
            .expectStatus()
            .isEqualTo(HttpStatus.FORBIDDEN)
            .returnResult(String.class)
            .getResponseBody();
    assertThat(body).contains("\"code\":\"household-context-mismatch\"");
  }

  @Test
  void ownHouseholdPassesSecurityAndReachesTheController() {
    String token = issueToken(ISSUER_KEYS, "u-1", "USER", HH_A, expiresIn());
    // Slice 3e: /api/items heeft nu een controller — 200 met (lege) lijst betekent
    // "door security + filter + mapping". (Vóór 3e was dit een 404-assertie.)
    restTestClient
        .get()
        .uri("/api/items")
        .header("Authorization", "Bearer " + token)
        .header("X-Household-Id", HH_A.toString())
        .exchange()
        .expectStatus()
        .isOk();
  }

  @Test
  void tokenWithoutHouseholdClaimOnApiIs403() {
    // Token zonder hh-claim (bijv. seed-admin vóór huishouden, issueWithoutHousehold-patroon):
    // geen referentie om de header tegenaan te testen → mismatch.
    String token = issueToken(ISSUER_KEYS, "admin-1", "ADMIN", null, expiresIn());
    restTestClient
        .get()
        .uri("/api/items")
        .header("Authorization", "Bearer " + token)
        .header("X-Household-Id", HH_A.toString())
        .exchange()
        .expectStatus()
        .isEqualTo(HttpStatus.FORBIDDEN);
  }

  // --- ROLE_ADMIN-claim → authorities (spec §4.7: /admin/** → 403 anders) ---

  @Test
  void userOnAdminPathIs403() {
    String token = issueToken(ISSUER_KEYS, "u-1", "USER", HH_A, expiresIn());
    restTestClient
        .get()
        .uri("/admin/submissions")
        .header("Authorization", "Bearer " + token)
        .exchange()
        .expectStatus()
        .isForbidden();
  }

  @Test
  void adminOnAdminPathPassesToTheController() {
    String token = issueToken(ISSUER_KEYS, "admin-1", "ADMIN", HH_A, expiresIn());
    // Slice 3g: /admin/submissions heeft nu een controller — 200 (lege queue) betekent
    // "ROLE_ADMIN-doorgelaten". (Vóór 3g was dit een 404-assertie.)
    restTestClient
        .get()
        .uri("/admin/submissions")
        .header("Authorization", "Bearer " + token)
        .exchange()
        .expectStatus()
        .isOk();
  }

  // --- Helpers: handmatige RS256-JWT-issuance (zie auth-service JwtTokenIssuer) ---

  private static Instant expiresIn() {
    return Instant.now().plusSeconds(300);
  }

  /** Claims sub/email/role/hh/hhRole/iat/exp; hh=null → huishouden-claims weg. */
  private static String issueToken(KeyPair keys, String sub, String role, UUID hh, Instant exp) {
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
    if (hh != null) {
      payload.append(",\"hh\":\"").append(hh).append("\",\"hhRole\":\"OWNER\"");
    }
    payload
        .append(",\"iat\":")
        .append(now)
        .append(",\"exp\":")
        .append(exp.getEpochSecond())
        .append("}");
    String header = base64Url("{\"alg\":\"RS256\",\"typ\":\"JWT\"}");
    String body = base64Url(payload.toString());
    return header + "." + body + "." + sign(keys.getPrivate(), header + "." + body);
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

  private static String base64Der(PublicKey key) {
    return Base64.getEncoder().encodeToString(key.getEncoded());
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
