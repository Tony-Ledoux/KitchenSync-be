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
 * voor niet-GLOBAL).
 *
 * <p>JWT-trust-retrofit (fase 5-slice 0): authenticatie via gateway-headers (X-User-Id/X-Household-
 * Id/X-Role + X-Gateway-Secret) i.p.v. RS256-tokens; subs blijven UUID's (§8.35).
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@AutoConfigureRestTestClient
class RecipeApiTest {

  @DynamicPropertySource
  static void properties(DynamicPropertyRegistry registry) {
    MySqlTestSupport.registerDatasourceProperties(registry);
    // JWT-trust-retrofit: recipe decodeert geen RS256 meer — alleen de gateway-secret telt.
  }

  @Autowired private RestTestClient restTestClient;
  @Autowired private RecipeRepository recipes;
  @Autowired private JdbcTemplate jdbc;

  private UUID householdA;
  private UUID householdB;
  private UUID userA;
  private UUID userB;
  private UUID globalRecipeId;

  @BeforeEach
  void setup() {
    householdA = UUID.randomUUID();
    householdB = UUID.randomUUID();
    userA = UUID.randomUUID();
    userB = UUID.randomUUID();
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

  private String createRecipeA(String name, String ean13) {
    String body =
        """
        {"name":"%s","description":"test","servings":2,
         "ingredients":[{"productEan13":"%s","quantity":250,"unit":"g"}],
         "tags":["diner"]}
        """
            .formatted(name, ean13);
    return GatewayHeaders.apply(restTestClient.post(), userA, householdA, "USER")
        .uri("/api/recipes")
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
        GatewayHeaders.apply(restTestClient.post(), userA, householdA, "USER")
            .uri("/api/recipes")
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

    GatewayHeaders.apply(restTestClient.post(), userA, householdA, "USER")
        .uri("/api/recipes")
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
        GatewayHeaders.apply(restTestClient.get(), userA, householdA, "USER")
            .uri("/api/recipes")
            .exchange()
            .expectStatus()
            .isOk()
            .returnResult(String.class)
            .getResponseBody();
    assertThat(listA).contains("Spaghetti Bolognese");
    assertThat(listA).contains("Pannenkoeken"); // GLOBAL is voor iedereen zichtbaar
    assertThat(listA).contains("\"total\":2");

    String listB =
        GatewayHeaders.apply(restTestClient.get(), userB, householdB, "USER")
            .uri("/api/recipes")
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
        GatewayHeaders.apply(restTestClient.get(), userA, householdA, "USER")
            .uri("/api/recipes?tag=diner")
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
        GatewayHeaders.apply(restTestClient.get(), userA, householdA, "USER")
            .uri("/api/recipes/" + id)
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
        GatewayHeaders.apply(restTestClient.get(), userB, householdB, "USER")
            .uri("/api/recipes/" + id)
            .exchange()
            .expectStatus()
            .isEqualTo(HttpStatus.FORBIDDEN)
            .returnResult(String.class)
            .getResponseBody();

    assertThat(response).contains("\"code\":\"forbidden\"");
  }

  @Test
  void detailOfUnknownRecipeIs404() {
    GatewayHeaders.apply(restTestClient.get(), userA, householdA, "USER")
        .uri("/api/recipes/" + UUID.randomUUID())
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
        GatewayHeaders.apply(restTestClient.post(), userA, householdA, "USER")
            .uri("/api/recipes/" + id + "/submit-for-review")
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
        GatewayHeaders.apply(restTestClient.post(), userA, householdA, "USER")
            .uri("/api/recipes/" + globalRecipeId + "/submit-for-review")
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
        GatewayHeaders.apply(restTestClient.post(), userA, householdA, "USER")
            .uri("/api/recipes/" + globalRecipeId + "/fork")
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
        GatewayHeaders.apply(restTestClient.post(), userA, householdA, "USER")
            .uri("/api/recipes/" + id + "/fork")
            .exchange()
            .expectStatus()
            .isEqualTo(HttpStatus.UNPROCESSABLE_CONTENT)
            .returnResult(String.class)
            .getResponseBody();

    assertThat(response).contains("\"code\":\"not-allowed\"");
  }

  @Test
  void forkUnknownRecipeIs404() {
    GatewayHeaders.apply(restTestClient.post(), userA, householdA, "USER")
        .uri("/api/recipes/" + UUID.randomUUID() + "/fork")
        .exchange()
        .expectStatus()
        .isNotFound();
  }

  // --- POST /api/recipes/{id}/ratings (slice 4e; V1-override dec 2026: meerdere ratings) ---

  @Test
  void rateNewRecipeShowsSummaryInDetail() {
    String created = createRecipeA("Spaghetti Bolognese", "8712345678913");
    String id = extractId(created);

    String response =
        GatewayHeaders.apply(restTestClient.post(), userA, householdA, "USER")
            .uri("/api/recipes/" + id + "/ratings")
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
        GatewayHeaders.apply(restTestClient.get(), userA, householdA, "USER")
            .uri("/api/recipes/" + id)
            .exchange()
            .expectStatus()
            .isOk()
            .returnResult(String.class)
            .getResponseBody();
    assertThat(detail).contains("\"averageScore\":5.0");
    assertThat(detail).contains("\"ratingCount\":1");
  }

  @Test
  void rateTwiceFromSameHouseholdCreatesTwoRatings() {
    String created = createRecipeA("Spaghetti Bolognese", "8712345678913");
    String id = extractId(created);

    String first = rate(id, userA, householdA, "{\"score\":5}");
    String second = rate(id, userA, householdA, "{\"score\":3,\"comment\":\"tweede keer\"}");

    // V1-override (gebruiker, dec 2026): meerdere ratings per huishouden toegestaan —
    // tweed POST maakt een TWEEDE rij (ander id); het summary aggregeert over alle rijen.
    String firstId = extractId(first);
    String secondId = extractId(second);
    assertThat(secondId).isNotEqualTo(firstId);
    assertThat(second).contains("\"score\":3");
    assertThat(second).contains("\"averageScore\":4.0"); // (5+3)/2
    assertThat(second).contains("\"ratingCount\":2");
  }

  @Test
  void rateWithInvalidScoreIs400() {
    String created = createRecipeA("Spaghetti Bolognese", "8712345678913");
    String id = extractId(created);

    String response =
        GatewayHeaders.apply(restTestClient.post(), userA, householdA, "USER")
            .uri("/api/recipes/" + id + "/ratings")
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

    GatewayHeaders.apply(restTestClient.post(), userB, householdB, "USER")
        .uri("/api/recipes/" + id + "/ratings")
        .contentType(MediaType.APPLICATION_JSON)
        .body("{\"score\":4}")
        .exchange()
        .expectStatus()
        .isEqualTo(HttpStatus.FORBIDDEN);
  }

  @Test
  void rateUnknownRecipeIs404() {
    GatewayHeaders.apply(restTestClient.post(), userA, householdA, "USER")
        .uri("/api/recipes/" + UUID.randomUUID() + "/ratings")
        .contentType(MediaType.APPLICATION_JSON)
        .body("{\"score\":4}")
        .exchange()
        .expectStatus()
        .isNotFound();
  }

  // --- Helper ---

  private String rate(String recipeId, UUID userId, UUID householdId, String body) {
    return GatewayHeaders.apply(restTestClient.post(), userId, householdId, "USER")
        .uri("/api/recipes/" + recipeId + "/ratings")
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
