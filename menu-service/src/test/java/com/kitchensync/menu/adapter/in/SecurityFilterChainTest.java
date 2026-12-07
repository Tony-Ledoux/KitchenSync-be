package com.kitchensync.menu.adapter.in;

import static org.assertj.core.api.Assertions.assertThat;

import com.kitchensync.menu.MySqlTestSupport;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.resttestclient.autoconfigure.AutoConfigureRestTestClient;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpStatus;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.client.RestTestClient;

/**
 * Security-laag op de draaiende app (fase 6, patroon inventory/recipe SecurityFilterChainTest):
 * authenticatie via gateway-headers (X-User-Id/X-Household-Id/X-Role + X-Gateway-Secret); zonder
 * secret/headers → 401; X-Role stuurt de ROLE_-authorities (/admin/** → 403 voor USER); de
 * household-context is een gevalideerd feit (gateway) — de service blijft fail-closed op een
 * ontbrekende X-Household-Id (400).
 *
 * <p>"Door de security-laag" is hier 404 met {@code not-found} (geen weekmenu voor een willekeurige
 * household) — de controller is gemapt, de request kwam dus door chain + filter + mapping.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@AutoConfigureRestTestClient
class SecurityFilterChainTest {

  static final UUID HH_A = UUID.randomUUID();

  @DynamicPropertySource
  static void properties(DynamicPropertyRegistry registry) {
    MySqlTestSupport.registerDatasourceProperties(registry);
    // JWT-trust: menu decodeert geen RS256 — alleen de gateway-secret telt (test-yml).
  }

  @Autowired private RestTestClient restTestClient;

  // --- Geen geldige authenticatie → 401 (security-chain, geen problem+json) ---

  @Test
  void apiWithoutHeadersIs401() {
    restTestClient.get().uri("/api/menus/next-week").exchange().expectStatus().isUnauthorized();
  }

  @Test
  void apiWithHeadersButNoSecretIs401() {
    restTestClient
        .get()
        .uri("/api/menus/next-week")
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
        .uri("/api/menus/next-week")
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
        .uri("/api/menus/next-week")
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
        .uri("/api/menus/next-week")
        .header("X-User-Id", "geen-uuid")
        .header("X-Household-Id", HH_A.toString())
        .header("X-Role", "USER")
        .header("X-Gateway-Secret", GatewayHeaders.SECRET)
        .exchange()
        .expectStatus()
        .isUnauthorized();
  }

  // --- X-Household-Id: fail-closed housekeeping op de service (400) ---

  @Test
  void missingHouseholdHeaderIs400() {
    String body =
        restTestClient
            .get()
            .uri("/api/menus/next-week")
            .header("X-User-Id", UUID.randomUUID().toString())
            .header("X-Role", "USER")
            .header("X-Gateway-Secret", GatewayHeaders.SECRET)
            .exchange()
            .expectStatus()
            .isEqualTo(HttpStatus.BAD_REQUEST)
            .returnResult(String.class)
            .getResponseBody();
    assertThat(body).contains("X-Household-Id");
  }

  // --- X-Role → ROLE_-authorities (spec §4.7: /admin/** → 403 anders) ---

  @Test
  void userOnAdminPathIs403() {
    restTestClient
        .get()
        .uri("/admin/users")
        .header("X-User-Id", UUID.randomUUID().toString())
        .header("X-Household-Id", HH_A.toString())
        .header("X-Role", "USER")
        .header("X-Gateway-Secret", GatewayHeaders.SECRET)
        .exchange()
        .expectStatus()
        .isForbidden();
  }

  // --- Geldige headers komen door de chain (404 not-found = geen menu voor HH_A) ---

  @Test
  void validHeadersReachTheController() {
    String body =
        restTestClient
            .get()
            .uri("/api/menus/next-week")
            .header("X-User-Id", UUID.randomUUID().toString())
            .header("X-Household-Id", HH_A.toString())
            .header("X-Role", "USER")
            .header("X-Gateway-Secret", GatewayHeaders.SECRET)
            .exchange()
            .expectStatus()
            .isEqualTo(HttpStatus.NOT_FOUND)
            .returnResult(String.class)
            .getResponseBody();
    assertThat(body).contains("\"code\":\"not-found\"");
  }
}
