package com.kitchensync.inventory.adapter.in;

import static org.assertj.core.api.Assertions.assertThat;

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
 * Slice 3c (herzien, JWT-trust-retrofit fase 5-slice 0) — security-laag op de draaiende app:
 * authenticatie via gateway-headers (X-User-Id/X-Household-Id/X-Role + X-Gateway-Secret); zonder
 * secret/headers → 401; X-Role stuurt de ROLE_-authorities (/admin/** → 403 voor USER); de
 * household-context is een gevalideerd feit (gateway) — de service blijft fail-closed op een
 * ontbrekende/kapotte X-Household-Id (400 met eigen code).
 *
 * <p>Er zijn nu controllers (slice 3d–3g): "door de security-laag" is 200 (lege lijst/queue),
 * "erachter geblokkerd" 400/401/403.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@AutoConfigureRestTestClient
@Testcontainers
class SecurityFilterChainTest {

  @Container
  @SuppressWarnings("resource")
  static final MongoDBContainer MONGO = new MongoDBContainer(DockerImageName.parse("mongo:8.0"));

  static final UUID HH_A = UUID.randomUUID();
  static final UUID HH_B = UUID.randomUUID();

  @DynamicPropertySource
  static void properties(DynamicPropertyRegistry registry) {
    registry.add("spring.data.mongodb.uri", MONGO::getReplicaSetUrl);
    // JWT-trust-retrofit: inventory decodeert geen RS256 meer — alleen de gateway-secret telt.
  }

  @Autowired private RestTestClient restTestClient;

  // --- Geen geldige authenticatie → 401 (security-chain, geen problem+json) ---

  @Test
  void apiWithoutHeadersIs401() {
    restTestClient.get().uri("/api/items").exchange().expectStatus().isUnauthorized();
  }

  @Test
  void apiWithHeadersButNoSecretIs401() {
    restTestClient
        .get()
        .uri("/api/items")
        .header("X-User-Id", UUID.randomUUID().toString())
        .header("X-Household-Id", HH_A.toString())
        .header("X-Role", "USER")
        .exchange()
        .expectStatus()
        .isUnauthorized();
  }

  @Test
  void apiWithWrongSecretIs401() {
    restTestClient
        .get()
        .uri("/api/items")
        .header("X-User-Id", UUID.randomUUID().toString())
        .header("X-Household-Id", HH_A.toString())
        .header("X-Role", "USER")
        .header("X-Gateway-Secret", "fout-secret")
        .exchange()
        .expectStatus()
        .isUnauthorized();
  }

  @Test
  void apiWithSecretButNoUserIdHeaderIs401() {
    restTestClient
        .get()
        .uri("/api/items")
        .header("X-Household-Id", HH_A.toString())
        .header("X-Role", "USER")
        .header("X-Gateway-Secret", GatewayHeaders.SECRET)
        .exchange()
        .expectStatus()
        .isUnauthorized();
  }

  @Test
  void apiWithNonUuidUserIdIs401() {
    restTestClient
        .get()
        .uri("/api/items")
        .header("X-User-Id", "geen-uuid")
        .header("X-Household-Id", HH_A.toString())
        .header("X-Role", "USER")
        .header("X-Gateway-Secret", GatewayHeaders.SECRET)
        .exchange()
        .expectStatus()
        .isUnauthorized();
  }

  // --- X-Household-Id: fail-closed housekeeping op de service (400, eigen code) ---

  @Test
  void missingHouseholdHeaderIs400() {
    String body =
        restTestClient
            .get()
            .uri("/api/items")
            .header("X-User-Id", UUID.randomUUID().toString())
            .header("X-Role", "USER")
            .header("X-Gateway-Secret", GatewayHeaders.SECRET)
            .exchange()
            .expectStatus()
            .isEqualTo(HttpStatus.BAD_REQUEST)
            .returnResult(String.class)
            .getResponseBody();
    assertThat(body).contains("\"code\":\"household-context-required\"");
  }

  @Test
  void malformedHouseholdHeaderIs400() {
    String body =
        restTestClient
            .get()
            .uri("/api/items")
            .header("X-User-Id", UUID.randomUUID().toString())
            .header("X-Household-Id", "geen-uuid")
            .header("X-Role", "USER")
            .header("X-Gateway-Secret", GatewayHeaders.SECRET)
            .exchange()
            .expectStatus()
            .isEqualTo(HttpStatus.BAD_REQUEST)
            .returnResult(String.class)
            .getResponseBody();
    assertThat(body).contains("\"code\":\"household-context-invalid\"");
  }

  @Test
  void ownHouseholdPassesSecurityAndReachesTheController() {
    // Slice 3e: /api/items heeft een controller — 200 met (lege) lijst betekent
    // "door security + filter + mapping".
    restTestClient
        .get()
        .uri("/api/items")
        .header("X-User-Id", UUID.randomUUID().toString())
        .header("X-Household-Id", HH_A.toString())
        .header("X-Role", "USER")
        .header("X-Gateway-Secret", GatewayHeaders.SECRET)
        .exchange()
        .expectStatus()
        .isOk();
  }

  // --- X-Role → ROLE_-authorities (spec §4.7: /admin/** → 403 anders) ---

  @Test
  void userOnAdminPathIs403() {
    restTestClient
        .get()
        .uri("/admin/submissions")
        .header("X-User-Id", UUID.randomUUID().toString())
        .header("X-Household-Id", HH_A.toString())
        .header("X-Role", "USER")
        .header("X-Gateway-Secret", GatewayHeaders.SECRET)
        .exchange()
        .expectStatus()
        .isForbidden();
  }

  @Test
  void adminOnAdminPathPassesToTheController() {
    // Slice 3g: /admin/submissions heeft een controller — 200 (lege queue) betekent
    // "ROLE_ADMIN-doorgelaten".
    restTestClient
        .get()
        .uri("/admin/submissions")
        .header("X-User-Id", UUID.randomUUID().toString())
        .header("X-Household-Id", HH_A.toString())
        .header("X-Role", "ADMIN")
        .header("X-Gateway-Secret", GatewayHeaders.SECRET)
        .exchange()
        .expectStatus()
        .isOk();
  }
}
