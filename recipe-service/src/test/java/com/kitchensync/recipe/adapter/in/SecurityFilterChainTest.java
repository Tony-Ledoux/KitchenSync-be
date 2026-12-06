package com.kitchensync.recipe.adapter.in;

import static org.assertj.core.api.Assertions.assertThat;

import com.kitchensync.recipe.MySqlTestSupport;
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
 * Slice 4c (herzien, JWT-trust-retrofit fase 5-slice 0) — security-laag op de draaiende app:
 * authenticatie via gateway-headers (X-User-Id/X-Household-Id/X-Role + X-Gateway-Secret); zonder
 * secret/headers → 401; X-Role stuurt de ROLE_-authorities (/admin/** → 403 voor USER); de
 * household-context is een gevalideerd feit (gateway) — de service blijft fail-closed op een
 * ontbrekende/kapotte X-Household-Id (400 met eigen code).
 *
 * <p>Slice 4d/4g: /api/recipes en /admin/submissions/recipes hebben controllers → "door de
 * security-laag" is een 200; "erachter geblokkerd" blijft 400/401/403. NB valkuil #38: 404-ankers
 * verouderen per slice — de 200-asserties zijn bij 4d/4g bijgewerkt.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@AutoConfigureRestTestClient
class SecurityFilterChainTest {

  @DynamicPropertySource
  static void properties(DynamicPropertyRegistry registry) {
    MySqlTestSupport.registerDatasourceProperties(registry);
    // JWT-trust-retrofit: recipe decodeert geen RS256 meer — alleen de gateway-secret telt.
  }

  @Autowired private RestTestClient restTestClient;

  private static final UUID HH_A = UUID.randomUUID();

  // --- Geen geldige authenticatie → 401 (security-chain, geen problem+json) ---

  @Test
  void apiWithoutHeadersIs401() {
    restTestClient.get().uri("/api/recipes").exchange().expectStatus().isUnauthorized();
  }

  @Test
  void apiWithHeadersButNoSecretIs401() {
    restTestClient
        .get()
        .uri("/api/recipes")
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
        .uri("/api/recipes")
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
        .uri("/api/recipes")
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
        .uri("/api/recipes")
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
            .uri("/api/recipes")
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
            .uri("/api/recipes")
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
    // Slice 4d: /api/recipes heeft een controller — 200 met (lege) lijst betekent
    // "door security + filter + mapping".
    restTestClient
        .get()
        .uri("/api/recipes")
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
        .uri("/admin/submissions/recipes")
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
    // Slice 4g: /admin/submissions/recipes bestaat (RecipeAdminController) → 200 betekent
    // "ROLE_ADMIN-doorgelaten".
    restTestClient
        .get()
        .uri("/admin/submissions/recipes")
        .header("X-User-Id", UUID.randomUUID().toString())
        .header("X-Household-Id", HH_A.toString())
        .header("X-Role", "ADMIN")
        .header("X-Gateway-Secret", GatewayHeaders.SECRET)
        .exchange()
        .expectStatus()
        .isOk();
  }

  // --- /internal/**: secret-guard, geen gateway-auth (slice 4h) ---

  @Test
  void internalWithoutSecretIs404() {
    restTestClient.get().uri("/internal/recipes").exchange().expectStatus().isNotFound();
  }

  @Test
  void internalWithWrongSecretIs404() {
    String body =
        restTestClient
            .get()
            .uri("/internal/recipes")
            .header("X-Internal-Secret", "fout-secret")
            .exchange()
            .expectStatus()
            .isNotFound()
            .returnResult(String.class)
            .getResponseBody();
    assertThat(body).contains("internal-forbidden");
  }

  @Test
  void internalWithCorrectSecretPassesTheGuard() {
    // Test-yml zet recipe.internal.secret=test-internal-secret. Slice 4h voegt de controller
    // toe: de guard passeert en de handler eist householdId + ids → 400 ZONDER
    // internal-forbidden-body = bewijs dat de guard zelf passeerde (§8.44-check).
    String body =
        restTestClient
            .get()
            .uri("/internal/recipes")
            .header("X-Internal-Secret", "test-internal-secret")
            .exchange()
            .expectStatus()
            .isBadRequest()
            .returnResult(String.class)
            .getResponseBody();
    assertThat(body == null || !body.contains("internal-forbidden"))
        .as("guard liet de call passeren (geen internal-forbidden-body)")
        .isTrue();
  }
}
