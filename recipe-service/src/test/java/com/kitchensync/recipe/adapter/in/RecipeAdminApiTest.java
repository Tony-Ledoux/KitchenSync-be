package com.kitchensync.recipe.adapter.in;

import static org.assertj.core.api.Assertions.assertThat;

import com.kitchensync.recipe.MySqlTestSupport;
import com.kitchensync.recipe.domain.Recipe;
import com.kitchensync.recipe.domain.RecipeIngredient;
import com.kitchensync.recipe.domain.RecipeRepository;
import java.math.BigDecimal;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.resttestclient.autoconfigure.AutoConfigureRestTestClient;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.client.RestTestClient;

/**
 * Slice 4g — admin-recepten (spec §4.2): submit-queue (PENDING), approve (→ GLOBAL), reject
 * (+reason, → HOUSEHOLD), directe GLOBAL-aanmaak en GLOBAL-only wijzigen. ROLE_ADMIN afgedwongen
 * door SecurityConfig (USER → 403). Tokens via {@link TestTokens}; subs zijn UUID's (§8.35).
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@AutoConfigureRestTestClient
class RecipeAdminApiTest {

  @DynamicPropertySource
  static void properties(DynamicPropertyRegistry registry) {
    MySqlTestSupport.registerDatasourceProperties(registry);
    registry.add("recipe.jwt.public-key-pem", TestTokens::base64DerPublicKey);
  }

  @Autowired private RestTestClient restTestClient;
  @Autowired private RecipeRepository recipes;
  @Autowired private JdbcTemplate jdbc;

  private UUID householdA;
  private String userToken;
  private String adminToken;

  @BeforeEach
  void setup() {
    householdA = UUID.randomUUID();
    userToken =
        bearer(
            TestTokens.token(
                UUID.randomUUID().toString(), "USER", householdA, TestTokens.expiresIn()));
    adminToken =
        bearer(
            TestTokens.token(
                UUID.randomUUID().toString(), "ADMIN", householdA, TestTokens.expiresIn()));
    cleanDatabase();
  }

  @AfterEach
  void tearDown() {
    cleanDatabase();
  }

  private void cleanDatabase() {
    jdbc.execute("DELETE FROM ratings");
    jdbc.execute("DELETE FROM recipe_ingredients");
    jdbc.execute("DELETE FROM recipe_tags");
    jdbc.execute("DELETE FROM recipes");
  }

  private static String bearer(String token) {
    return "Bearer " + token;
  }

  private UUID seedPendingRecipe(String name) {
    return recipes
        .save(
            Recipe.createHousehold(
                    UUID.randomUUID(),
                    householdA,
                    name,
                    null,
                    2,
                    List.of(new RecipeIngredient("8712345678906", BigDecimal.ONE, "stuks")),
                    Set.of())
                .submitForReview(UUID.randomUUID()))
        .id();
  }

  // --- GET /admin/submissions/recipes ---

  @Test
  void submissionsListShowsPendingRecipes() {
    seedPendingRecipe("Wortelpasta");

    String body =
        restTestClient
            .get()
            .uri("/admin/submissions/recipes")
            .header("Authorization", adminToken)
            .exchange()
            .expectStatus()
            .isOk()
            .returnResult(String.class)
            .getResponseBody();

    assertThat(body).contains("Wortelpasta");
    assertThat(body).contains("\"scope\":\"PENDING\"");
  }

  @Test
  void userOnAdminPathIs403() {
    restTestClient
        .get()
        .uri("/admin/submissions/recipes")
        .header("Authorization", userToken)
        .exchange()
        .expectStatus()
        .isForbidden();
  }

  // --- POST /admin/submissions/recipes/{id}/approve ---

  @Test
  void approveMovesPendingToGlobal() {
    UUID pendingId = seedPendingRecipe("Wortelpasta");

    String body =
        restTestClient
            .post()
            .uri("/admin/submissions/recipes/" + pendingId + "/approve")
            .header("Authorization", adminToken)
            .exchange()
            .expectStatus()
            .isOk()
            .returnResult(String.class)
            .getResponseBody();

    assertThat(body).contains("\"scope\":\"GLOBAL\"");
    // Audit blijft bewaard (domein-approve): submittedBy/submittedAt zijn niet null.
    assertThat(body).contains("\"submittedByUserId\"");
  }

  @Test
  void approveOfNonPendingIs422() {
    // Eerst een HOUSEHOLD-recept aanmaken (schone DB per test; de empty-list gaf een
    // NoSuchElementException i.p.v. een zinvolle fout).
    UUID householdRecipeId =
        recipes
            .save(
                Recipe.createHousehold(
                    UUID.randomUUID(),
                    householdA,
                    "Prive recept",
                    null,
                    2,
                    List.of(new RecipeIngredient("8712345678906", BigDecimal.ONE, "stuks")),
                    Set.of()))
            .id();

    String body =
        restTestClient
            .post()
            .uri("/admin/submissions/recipes/" + householdRecipeId + "/approve")
            .header("Authorization", adminToken)
            .exchange()
            .expectStatus()
            .isEqualTo(HttpStatus.UNPROCESSABLE_CONTENT)
            .returnResult(String.class)
            .getResponseBody();

    assertThat(body).contains("\"code\":\"not-allowed\"");
  }

  // --- POST /admin/submissions/recipes/{id}/reject ---

  @Test
  void rejectMovesPendingBackToHouseholdWithReason() {
    UUID pendingId = seedPendingRecipe("Wortelpasta");

    String body =
        restTestClient
            .post()
            .uri("/admin/submissions/recipes/" + pendingId + "/reject")
            .header("Authorization", adminToken)
            .contentType(MediaType.APPLICATION_JSON)
            .body("{\"reason\":\"te weinig ingredienten\"}")
            .exchange()
            .expectStatus()
            .isOk()
            .returnResult(String.class)
            .getResponseBody();

    assertThat(body).contains("\"scope\":\"HOUSEHOLD\"");
    assertThat(body).contains("\"rejectionReason\":\"te weinig ingredienten\"");
  }

  @Test
  void rejectWithoutReasonIs400() {
    UUID pendingId = seedPendingRecipe("Wortelpasta");

    String body =
        restTestClient
            .post()
            .uri("/admin/submissions/recipes/" + pendingId + "/reject")
            .header("Authorization", adminToken)
            .contentType(MediaType.APPLICATION_JSON)
            .body("{}")
            .exchange()
            .expectStatus()
            .isBadRequest()
            .returnResult(String.class)
            .getResponseBody();

    assertThat(body).contains("\"code\":\"bad-request\"");
  }

  // --- POST /admin/recipes (direct GLOBAL) ---

  @Test
  void createGlobalRecipe() {
    String body =
        """
        {"name":"Pannenkoeken","servings":4,
         "ingredients":[{"productEan13":"8712345678906","quantity":2,"unit":"stuks"}],
         "tags":["DESSERT"]}
        """;

    String response =
        restTestClient
            .post()
            .uri("/admin/recipes")
            .header("Authorization", adminToken)
            .contentType(MediaType.APPLICATION_JSON)
            .body(body)
            .exchange()
            .expectStatus()
            .isCreated()
            .returnResult(String.class)
            .getResponseBody();

    assertThat(response).contains("\"name\":\"Pannenkoeken\"");
    assertThat(response).contains("\"scope\":\"GLOBAL\"");
  }

  @Test
  void createWithoutIngredientsIs400() {
    String body = "{\"name\":\"Leeg\",\"servings\":2,\"ingredients\":[]}";

    restTestClient
        .post()
        .uri("/admin/recipes")
        .header("Authorization", adminToken)
        .contentType(MediaType.APPLICATION_JSON)
        .body(body)
        .exchange()
        .expectStatus()
        .isBadRequest();
  }

  // --- PUT /admin/recipes/{id} (GLOBAL-only) ---

  @Test
  void updateGlobalRecipe() {
    UUID globalId =
        recipes
            .save(
                Recipe.createGlobal(
                    UUID.randomUUID(),
                    "Oud recept",
                    null,
                    2,
                    List.of(new RecipeIngredient("8712345678906", BigDecimal.ONE, "stuks")),
                    Set.of()))
            .id();

    String body =
        """
        {"name":"Nieuwe naam","servings":3,
         "ingredients":[{"productEan13":"8712345678906","quantity":3,"unit":"stuks"}]}
        """;

    String response =
        restTestClient
            .put()
            .uri("/admin/recipes/" + globalId)
            .header("Authorization", adminToken)
            .contentType(MediaType.APPLICATION_JSON)
            .body(body)
            .exchange()
            .expectStatus()
            .isOk()
            .returnResult(String.class)
            .getResponseBody();

    assertThat(response).contains("\"name\":\"Nieuwe naam\"");
  }

  @Test
  void updateHouseholdRecipeIs422() {
    UUID householdRecipeId =
        recipes
            .save(
                Recipe.createHousehold(
                    UUID.randomUUID(),
                    householdA,
                    "Prive recept",
                    null,
                    2,
                    List.of(new RecipeIngredient("8712345678906", BigDecimal.ONE, "stuks")),
                    Set.of()))
            .id();

    String body =
        """
        {"name":"X","servings":2,
         "ingredients":[{"productEan13":"8712345678906","quantity":1,"unit":"stuks"}]}
        """;

    String response =
        restTestClient
            .put()
            .uri("/admin/recipes/" + householdRecipeId)
            .header("Authorization", adminToken)
            .contentType(MediaType.APPLICATION_JSON)
            .body(body)
            .exchange()
            .expectStatus()
            .isEqualTo(HttpStatus.UNPROCESSABLE_CONTENT)
            .returnResult(String.class)
            .getResponseBody();

    assertThat(response).contains("\"code\":\"not-allowed\"");
  }
}
