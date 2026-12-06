package com.kitchensync.recipe.adapter.in;

import static org.assertj.core.api.Assertions.assertThat;

import com.kitchensync.recipe.MySqlTestSupport;
import java.time.Instant;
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
 * Slice 4c — security-laag op de draaiende app (spec §4.7): RS256-decode met de gedeelde public-key
 * (recipe.jwt.public-key-pem), role-claim → ROLE_-authorities (/admin/** → 403 voor USER) en
 * X-Household-Id ↔ hh-claim validatie op /api/** (400 bij ontbreekt/ongeldig, 403 bij mismatch).
 *
 * <p>Slice 4d: /api/recipes bestaat → "door de security-laag" is een 200 op de list; "erachter
 * geblokkerd" blijft 400/401/403. NB valkuil #38: 404-ankers verouderen per slice — de
 * list-assertie is bij 4d naar 200 bijgewerkt. Tokens: TestTokens (eigen test-keypair, ingeplant
 * via {@code recipe.jwt.public-key-pem}).
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@AutoConfigureRestTestClient
class SecurityFilterChainTest {

  @DynamicPropertySource
  static void properties(DynamicPropertyRegistry registry) {
    MySqlTestSupport.registerDatasourceProperties(registry);
    registry.add("recipe.jwt.public-key-pem", TestTokens::base64DerPublicKey);
  }

  @Autowired private RestTestClient restTestClient;

  private static final UUID HH_A = UUID.randomUUID();
  private static final UUID HH_B = UUID.randomUUID();

  // --- JWT-checks (geen geldige token → 401) ---

  @Test
  void apiWithoutTokenIs401() {
    restTestClient.get().uri("/api/recipes").exchange().expectStatus().isUnauthorized();
  }

  @Test
  void expiredTokenIs401() {
    String token = TestTokens.token("u-1", "USER", HH_A, Instant.now().minusSeconds(60));
    restTestClient
        .get()
        .uri("/api/recipes")
        .header("Authorization", "Bearer " + token)
        .header("X-Household-Id", HH_A.toString())
        .exchange()
        .expectStatus()
        .isUnauthorized();
  }

  // --- X-Household-Id ↔ hh-claim (spec §4.7: gevalideerd tegen de token-claims) ---

  @Test
  void missingHouseholdHeaderIs400() {
    String token = TestTokens.token("u-1", "USER", HH_A, TestTokens.expiresIn());
    String body =
        restTestClient
            .get()
            .uri("/api/recipes")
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
    String token = TestTokens.token("u-1", "USER", HH_A, TestTokens.expiresIn());
    String body =
        restTestClient
            .get()
            .uri("/api/recipes")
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
    String token = TestTokens.token("u-1", "USER", HH_A, TestTokens.expiresIn());
    String body =
        restTestClient
            .get()
            .uri("/api/recipes")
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
  void tokenWithoutHouseholdClaimOnApiIs403() {
    // Token zonder hh-claim (bootstrap-patroon issueWithoutHousehold): geen referentie om
    // de header tegenaan te testen → mismatch.
    String token = TestTokens.tokenWithoutHousehold("admin-1", "ADMIN", TestTokens.expiresIn());
    restTestClient
        .get()
        .uri("/api/recipes")
        .header("Authorization", "Bearer " + token)
        .header("X-Household-Id", HH_A.toString())
        .exchange()
        .expectStatus()
        .isEqualTo(HttpStatus.FORBIDDEN);
  }

  @Test
  void validTokenPassesSecurityAndFilter() {
    String token = TestTokens.token("u-1", "USER", HH_A, TestTokens.expiresIn());
    // Slice 4d: /api/recipes bestaat → 200 betekent "door security + filter + controller".
    // (Valkuil #38: deze 404-anker was bewust 404 in slice 4c.)
    restTestClient
        .get()
        .uri("/api/recipes")
        .header("Authorization", "Bearer " + token)
        .header("X-Household-Id", HH_A.toString())
        .exchange()
        .expectStatus()
        .isOk();
  }

  // --- ROLE_ADMIN-claim → authorities (spec §4.7: /admin/** → 403 anders) ---

  @Test
  void userOnAdminPathIs403() {
    String token = TestTokens.token("u-1", "USER", HH_A, TestTokens.expiresIn());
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
    String token = TestTokens.token("admin-1", "ADMIN", HH_A, TestTokens.expiresIn());
    // Slice 4g: /admin/submissions/recipes bestaat (RecipeAdminController) → 200 betekent
    // "ROLE_ADMIN-doorgelaten". (Valkuil #38: dit was bewust 404 in slice 4c.)
    restTestClient
        .get()
        .uri("/admin/submissions/recipes")
        .header("Authorization", "Bearer " + token)
        .exchange()
        .expectStatus()
        .isOk();
  }

  // --- /internal/**: secret-guard, geen JWT (slice 4h voegt de endpoints toe) ---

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
