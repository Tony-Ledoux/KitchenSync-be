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
 * Slice 4d — recepten-API tegen de draaiende app op echte MySQL (Testcontainers): GET list/detail
 * (effectieve catalogus + tenant-isolatie + rating-summary-velden), POST handmatig (HOUSEHOLD),
 * submit-for-review (HOUSEHOLD → PENDING, 422 voor GLOBAL) en fork (GLOBAL → eigen HOUSEHOLD, 422
 * voor niet-GLOBAL). Tokens via {@link TestTokens}; subs zijn UUID's (§8.35).
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@AutoConfigureRestTestClient
class RecipeApiTest {

  @DynamicPropertySource
  static void properties(DynamicPropertyRegistry registry) {
    MySqlTestSupport.registerDatasourceProperties(registry);
    registry.add("recipe.jwt.public-key-pem", TestTokens::base64DerPublicKey);
  }

  @Autowired private RestTestClient restTestClient;
  @Autowired private RecipeRepository recipes;
  @Autowired private JdbcTemplate jdbc;

  private UUID householdA;
  private UUID householdB;
  private String tokenA;
  private String tokenB;
  private UUID globalRecipeId;

  @BeforeEach
  void setup() {
    householdA = UUID.randomUUID();
    householdB = UUID.randomUUID();
    tokenA =
        bearer(
            TestTokens.token(
                UUID.randomUUID().toString(), "USER", householdA, TestTokens.expiresIn()));
    tokenB =
        bearer(
            TestTokens.token(
                UUID.randomUUID().toString(), "USER", householdB, TestTokens.expiresIn()));
    // Schone slate: de gedeelde Testcontainers-MySQL overleeft testklassen (FK-volgorde:
    // kind-tabellen eerst).
    cleanDatabase();
    globalRecipeId =
        recipes
            .save(
                Recipe.createGlobal(
                    UUID.randomUUID(),
                    "Pannenkoeken",
                    "Dunne Nederlandse pannenkoeken",
                    4,
                    List.of(new RecipeIngredient("8712345678906", BigDecimal.ONE, "stuks")),
                    Set.of("DESSERT", "KIDS")))
            .id();
  }

  /**
   * Een GLOBAL recept uit deze klasse lekt in andere testklassen (RecipeRepositoryAdapterTest
   * assertteert op een schone state — gemeten slice 4d). Daarom ook ná elke test opschonen.
   */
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
    // Valkuil §8.15: zelf "Bearer " + token — een kaal token geeft een stille 401.
    return "Bearer " + token;
  }

  private String createRecipeA(String name, String ean13) {
    String body =
        """
        {"name":"%s","description":"test","servings":2,
         "ingredients":[{"productEan13":"%s","quantity":250,"unit":"g"}],
         "tags":["diner"]}
        """
            .formatted(name, ean13);
    return restTestClient
        .post()
        .uri("/api/recipes")
        .header("Authorization", tokenA)
        .header("X-Household-Id", householdA.toString())
        .contentType(MediaType.APPLICATION_JSON)
        .body(body)
        .exchange()
        .expectStatus()
        .isCreated()
        .returnResult(String.class)
        .getResponseBody();
  }

  // --- POST /api/recipes (handmatig → HOUSEHOLD) ---

  @Test
  void createHouseholdRecipe() {
    String response = createRecipeA("Spaghetti Bolognese", "8712345678913");

    assertThat(response).contains("\"name\":\"Spaghetti Bolognese\"");
    assertThat(response).contains("\"scope\":\"HOUSEHOLD\"");
    assertThat(response).contains("\"aiGenerated\":false");
    assertThat(response).contains("\"tags\":[\"DINER\"]"); // domein normaliseert tags
    assertThat(response).contains("\"productEan13\":\"8712345678913\"");
    assertThat(response).contains("\"averageScore\":null");
    assertThat(response).contains("\"ratingCount\":0");
  }

  @Test
  void createWithNoIngredientsIs400() {
    String body =
        """
        {"name":"Leeg recept","servings":2,"ingredients":[]}
        """;

    String response =
        restTestClient
            .post()
            .uri("/api/recipes")
            .header("Authorization", tokenA)
            .header("X-Household-Id", householdA.toString())
            .contentType(MediaType.APPLICATION_JSON)
            .body(body)
            .exchange()
            .expectStatus()
            .isBadRequest()
            .returnResult(String.class)
            .getResponseBody();

    assertThat(response).contains("\"code\":\"bad-request\"");
  }

  @Test
  void createWithInvalidEanIs400() {
    String body =
        """
{"name":"Fout","servings":2,"ingredients":[{"productEan13":"geen-ean","quantity":1,"unit":"g"}]}
""";

    restTestClient
        .post()
        .uri("/api/recipes")
        .header("Authorization", tokenA)
        .header("X-Household-Id", householdA.toString())
        .contentType(MediaType.APPLICATION_JSON)
        .body(body)
        .exchange()
        .expectStatus()
        .isBadRequest();
  }

  // --- GET /api/recipes (effectieve catalogus + tenant-isolatie) ---

  @Test
  void listShowsOwnAndGlobalButNotForeign() {
    createRecipeA("Spaghetti Bolognese", "8712345678913");

    String listA =
        restTestClient
            .get()
            .uri("/api/recipes")
            .header("Authorization", tokenA)
            .header("X-Household-Id", householdA.toString())
            .exchange()
            .expectStatus()
            .isOk()
            .returnResult(String.class)
            .getResponseBody();
    assertThat(listA).contains("Spaghetti Bolognese");
    assertThat(listA).contains("Pannenkoeken"); // GLOBAL is voor iedereen zichtbaar
    assertThat(listA).contains("\"total\":2");

    String listB =
        restTestClient
            .get()
            .uri("/api/recipes")
            .header("Authorization", tokenB)
            .header("X-Household-Id", householdB.toString())
            .exchange()
            .expectStatus()
            .isOk()
            .returnResult(String.class)
            .getResponseBody();
    assertThat(listB).contains("Pannenkoeken");
    assertThat(listB).doesNotContain("Spaghetti Bolognese"); // tenant-isolatie (negatieve case)
  }

  @Test
  void listFiltersOnTag() {
    createRecipeA("Spaghetti Bolognese", "8712345678913");

    String filtered =
        restTestClient
            .get()
            .uri("/api/recipes?tag=diner")
            .header("Authorization", tokenA)
            .header("X-Household-Id", householdA.toString())
            .exchange()
            .expectStatus()
            .isOk()
            .returnResult(String.class)
            .getResponseBody();
    assertThat(filtered).contains("Spaghetti Bolognese");
    assertThat(filtered).doesNotContain("Pannenkoeken"); // tag DESSERT, niet DINER
  }

  // --- GET /api/recipes/{id} (detail + tenant-grens) ---

  @Test
  void detailOfOwnRecipeIs200() {
    String created = createRecipeA("Spaghetti Bolognese", "8712345678913");
    String id = extractId(created);

    String detail =
        restTestClient
            .get()
            .uri("/api/recipes/" + id)
            .header("Authorization", tokenA)
            .header("X-Household-Id", householdA.toString())
            .exchange()
            .expectStatus()
            .isOk()
            .returnResult(String.class)
            .getResponseBody();

    assertThat(detail).contains("\"name\":\"Spaghetti Bolognese\"");
  }

  @Test
  void detailOfForeignHouseholdRecipeIs403() {
    String created = createRecipeA("Spaghetti Bolognese", "8712345678913");
    String id = extractId(created);

    String response =
        restTestClient
            .get()
            .uri("/api/recipes/" + id)
            .header("Authorization", tokenB)
            .header("X-Household-Id", householdB.toString())
            .exchange()
            .expectStatus()
            .isEqualTo(HttpStatus.FORBIDDEN)
            .returnResult(String.class)
            .getResponseBody();

    assertThat(response).contains("\"code\":\"forbidden\"");
  }

  @Test
  void detailOfUnknownRecipeIs404() {
    restTestClient
        .get()
        .uri("/api/recipes/" + UUID.randomUUID())
        .header("Authorization", tokenA)
        .header("X-Household-Id", householdA.toString())
        .exchange()
        .expectStatus()
        .isNotFound();
  }

  // --- POST /api/recipes/{id}/submit-for-review ---

  @Test
  void submitForReviewMovesHouseholdToPending() {
    String created = createRecipeA("Spaghetti Bolognese", "8712345678913");
    String id = extractId(created);

    String response =
        restTestClient
            .post()
            .uri("/api/recipes/" + id + "/submit-for-review")
            .header("Authorization", tokenA)
            .header("X-Household-Id", householdA.toString())
            .exchange()
            .expectStatus()
            .isOk()
            .returnResult(String.class)
            .getResponseBody();

    assertThat(response).contains("\"scope\":\"PENDING\"");
  }

  @Test
  void submitGlobalRecipeIs422() {
    String response =
        restTestClient
            .post()
            .uri("/api/recipes/" + globalRecipeId + "/submit-for-review")
            .header("Authorization", tokenA)
            .header("X-Household-Id", householdA.toString())
            .exchange()
            .expectStatus()
            .isEqualTo(HttpStatus.UNPROCESSABLE_CONTENT)
            .returnResult(String.class)
            .getResponseBody();

    assertThat(response).contains("\"code\":\"not-allowed\"");
  }

  // --- POST /api/recipes/{id}/fork ---

  @Test
  void forkGlobalCreatesOwnHouseholdEntry() {
    String response =
        restTestClient
            .post()
            .uri("/api/recipes/" + globalRecipeId + "/fork")
            .header("Authorization", tokenA)
            .header("X-Household-Id", householdA.toString())
            .exchange()
            .expectStatus()
            .isCreated()
            .returnResult(String.class)
            .getResponseBody();

    assertThat(response).contains("\"name\":\"Pannenkoeken\"");
    assertThat(response).contains("\"scope\":\"HOUSEHOLD\"");
    assertThat(response).contains("\"forkedFromRecipeId\":\"" + globalRecipeId + "\"");
    assertThat(response).contains("\"ownerHouseholdId\":\"" + householdA + "\"");
  }

  @Test
  void forkOfHouseholdRecipeIs422() {
    String created = createRecipeA("Spaghetti Bolognese", "8712345678913");
    String id = extractId(created);

    String response =
        restTestClient
            .post()
            .uri("/api/recipes/" + id + "/fork")
            .header("Authorization", tokenA)
            .header("X-Household-Id", householdA.toString())
            .exchange()
            .expectStatus()
            .isEqualTo(HttpStatus.UNPROCESSABLE_CONTENT)
            .returnResult(String.class)
            .getResponseBody();

    assertThat(response).contains("\"code\":\"not-allowed\"");
  }

  @Test
  void forkUnknownRecipeIs404() {
    restTestClient
        .post()
        .uri("/api/recipes/" + UUID.randomUUID() + "/fork")
        .header("Authorization", tokenA)
        .header("X-Household-Id", householdA.toString())
        .exchange()
        .expectStatus()
        .isNotFound();
  }

  // --- POST /api/recipes/{id}/ratings (slice 4e: upsert per huishouden, default V1) ---

  @Test
  void rateNewRecipeShowsSummaryInDetail() {
    String created = createRecipeA("Spaghetti Bolognese", "8712345678913");
    String id = extractId(created);

    String response =
        restTestClient
            .post()
            .uri("/api/recipes/" + id + "/ratings")
            .header("Authorization", tokenA)
            .header("X-Household-Id", householdA.toString())
            .contentType(MediaType.APPLICATION_JSON)
            .body("{\"score\":5,\"comment\":\"Lekker\"}")
            .exchange()
            .expectStatus()
            .isOk()
            .returnResult(String.class)
            .getResponseBody();

    assertThat(response).contains("\"score\":5");
    assertThat(response).contains("\"averageScore\":5.0");
    assertThat(response).contains("\"ratingCount\":1");

    String detail =
        restTestClient
            .get()
            .uri("/api/recipes/" + id)
            .header("Authorization", tokenA)
            .header("X-Household-Id", householdA.toString())
            .exchange()
            .expectStatus()
            .isOk()
            .returnResult(String.class)
            .getResponseBody();
    assertThat(detail).contains("\"averageScore\":5.0");
    assertThat(detail).contains("\"ratingCount\":1");
  }

  @Test
  void rateTwiceUpsertsPerHousehold() {
    String created = createRecipeA("Spaghetti Bolognese", "8712345678913");
    String id = extractId(created);

    String first = rate(id, tokenA, householdA, "{\"score\":5}");
    String second = rate(id, tokenA, householdA, "{\"score\":3,\"comment\":\"tweede keer\"}");

    // Upsert: zelfde id, nieuwe score; summary blijft 1 stem (gebruikersbeslissing V1).
    String firstId = extractId(first);
    String secondId = extractId(second);
    assertThat(secondId).isEqualTo(firstId);
    assertThat(second).contains("\"score\":3");
    assertThat(second).contains("\"averageScore\":3.0");
    assertThat(second).contains("\"ratingCount\":1");
  }

  @Test
  void rateWithInvalidScoreIs400() {
    String created = createRecipeA("Spaghetti Bolognese", "8712345678913");
    String id = extractId(created);

    String response =
        restTestClient
            .post()
            .uri("/api/recipes/" + id + "/ratings")
            .header("Authorization", tokenA)
            .header("X-Household-Id", householdA.toString())
            .contentType(MediaType.APPLICATION_JSON)
            .body("{\"score\":6}")
            .exchange()
            .expectStatus()
            .isBadRequest()
            .returnResult(String.class)
            .getResponseBody();

    assertThat(response).contains("\"code\":\"bad-request\"");
  }

  @Test
  void rateForeignHouseholdRecipeIs403() {
    String created = createRecipeA("Spaghetti Bolognese", "8712345678913");
    String id = extractId(created);

    restTestClient
        .post()
        .uri("/api/recipes/" + id + "/ratings")
        .header("Authorization", tokenB)
        .header("X-Household-Id", householdB.toString())
        .contentType(MediaType.APPLICATION_JSON)
        .body("{\"score\":4}")
        .exchange()
        .expectStatus()
        .isEqualTo(HttpStatus.FORBIDDEN);
  }

  @Test
  void rateUnknownRecipeIs404() {
    restTestClient
        .post()
        .uri("/api/recipes/" + UUID.randomUUID() + "/ratings")
        .header("Authorization", tokenA)
        .header("X-Household-Id", householdA.toString())
        .contentType(MediaType.APPLICATION_JSON)
        .body("{\"score\":4}")
        .exchange()
        .expectStatus()
        .isNotFound();
  }

  // --- Helper ---

  private String rate(String recipeId, String token, UUID householdId, String body) {
    return restTestClient
        .post()
        .uri("/api/recipes/" + recipeId + "/ratings")
        .header("Authorization", token)
        .header("X-Household-Id", householdId.toString())
        .contentType(MediaType.APPLICATION_JSON)
        .body(body)
        .exchange()
        .expectStatus()
        .isOk()
        .returnResult(String.class)
        .getResponseBody();
  }

  /** Eerste "id"-veld uit een JSON-antwoord (test-hulp, geen JSON-library-nodig). */
  private static String extractId(String json) {
    int start = json.indexOf("\"id\":\"") + "\"id\":\"".length();
    return json.substring(start, json.indexOf('"', start));
  }
}
