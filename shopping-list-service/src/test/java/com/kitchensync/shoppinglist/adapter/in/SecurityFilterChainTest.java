package com.kitchensync.shoppinglist.adapter.in;

import com.kitchensync.shoppinglist.PostgresTestSupport;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.resttestclient.autoconfigure.AutoConfigureRestTestClient;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.client.RestTestClient;

/**
 * Security-laag op de draaiende app (fase 6, patroon inventory/menu SecurityFilterChainTest):
 * authenticatie via gateway-headers (X-User-Id/X-Household-Id/X-Role + X-Gateway-Secret); zonder
 * secret/headers → 401; een geldige set komt door de chain (404 = lijst bestaat niet, maar de
 * request is geautoriseerd).
 *
 * <p>Shopping-list heeft geen /admin-endpoints — de admin-matcher in de chain is een forward-
 * compatible matcher (spec §4.7: admin-governance leeft in inventory/recipe).
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@AutoConfigureRestTestClient
class SecurityFilterChainTest {

  @DynamicPropertySource
  static void properties(DynamicPropertyRegistry registry) {
    PostgresTestSupport.registerDatasourceProperties(registry);
    // JWT-trust: shopping-list decodeert geen RS256 — alleen de gateway-secret telt (test-yml).
  }

  @Autowired private RestTestClient restTestClient;

  // --- Geen geldige authenticatie → 401 (security-chain, geen problem+json) ---

  @Test
  void apiWithoutHeadersIs401() {
    restTestClient
        .get()
        .uri("/api/shopping-lists/" + UUID.randomUUID())
        .exchange()
        .expectStatus()
        .isUnauthorized();
  }

  @Test
  void apiWithHeadersButNoSecretIs401() {
    restTestClient
        .get()
        .uri("/api/shopping-lists/" + UUID.randomUUID())
        .header("X-User-Id", UUID.randomUUID().toString())
        .header("X-Household-Id", UUID.randomUUID().toString())
        .header("X-Role", "USER")
        .exchange()
        .expectStatus()
        .isUnauthorized();
  }

  @Test
  void apiWithWrongSecretIs401() {
    restTestClient
        .get()
        .uri("/api/shopping-lists/" + UUID.randomUUID())
        .header("X-User-Id", UUID.randomUUID().toString())
        .header("X-Household-Id", UUID.randomUUID().toString())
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
        .uri("/api/shopping-lists/" + UUID.randomUUID())
        .header("X-Household-Id", UUID.randomUUID().toString())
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
        .uri("/api/shopping-lists/" + UUID.randomUUID())
        .header("X-User-Id", "geen-uuid")
        .header("X-Household-Id", UUID.randomUUID().toString())
        .header("X-Role", "USER")
        .header("X-Gateway-Secret", GatewayHeaders.SECRET)
        .exchange()
        .expectStatus()
        .isUnauthorized();
  }

  // --- Geldige headers komen door de chain (404 = lijst bestaat niet, maar geautoriseerd) ---

  @Test
  void validHeadersReachTheController() {
    restTestClient
        .get()
        .uri("/api/shopping-lists/" + UUID.randomUUID())
        .header("X-User-Id", UUID.randomUUID().toString())
        .header("X-Household-Id", UUID.randomUUID().toString())
        .header("X-Role", "USER")
        .header("X-Gateway-Secret", GatewayHeaders.SECRET)
        .exchange()
        .expectStatus()
        .isNotFound();
  }

  // --- Internal-routes: de guard is de X-Internal-Secret-filter (geen gateway-auth) ---

  @Test
  void internalRouteWithoutSecretIs404() {
    // Fail-closed (§8.57-patroon): zonder geldige X-Internal-Secret → 404, nooit 401/200.
    restTestClient.get().uri("/internal/shopping-lists/x").exchange().expectStatus().isNotFound();
  }
}
