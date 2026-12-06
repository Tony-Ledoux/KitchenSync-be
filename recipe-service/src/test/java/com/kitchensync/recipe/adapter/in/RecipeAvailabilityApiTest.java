package com.kitchensync.recipe.adapter.in;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.kitchensync.recipe.MySqlTestSupport;
import com.kitchensync.recipe.application.InventoryClient;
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
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.client.RestTestClient;

/**
 * Slice 4f — available + generate (spec §4.4/§5.3, defaults V3/V4): GET /api/recipes/available
 * (coverage-ranking + missingOnly + allergeen-filter) en POST /api/recipes/generate (zonder LLM →
 * bestaand beste recept, 200 + metadata). De InventoryClient is een stub (test-config) — geen
 * outbound calls.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@AutoConfigureRestTestClient
@Import(RecipeAvailabilityApiTest.InventoryStubConfig.class)
class RecipeAvailabilityApiTest {

  @DynamicPropertySource
  static void properties(DynamicPropertyRegistry registry) {
    MySqlTestSupport.registerDatasourceProperties(registry);
    registry.add("recipe.jwt.public-key-pem", TestTokens::base64DerPublicKey);
  }

  @TestConfiguration
  static class InventoryStubConfig {
    // @Primary: deze test-stub wint van de app-stub (StubClientConfig, stub-clients-profile) —
    // twee InventoryClient-beans zonder primary = NoUniqueBeanDefinitionException (gemeten 4f).
    @Bean
    @org.springframework.context.annotation.Primary
    InventoryClient testInventoryClient() {
      InventoryClient client = mock(InventoryClient.class);
      when(client.stockedEans(eq(HH_AHolder.HH_A))).thenReturn(List.of(EAN_MELK, EAN_EIEREN));
      when(client.allergensForEans(anyList(), eq(HH_AHolder.HH_A)))
          .thenReturn(java.util.Map.of(EAN_MEEL, List.of("gluten")));
      return client;
    }
  }

  /** Statische HH/EAN-conventies (de mock-stub is statisch; householdA past hierop). */
  static final class HH_AHolder {
    static final UUID HH_A = UUID.fromString("00000000-0000-0000-0000-0000000000a1");
  }

  static final String EAN_MELK = "8710000000000";
  static final String EAN_EIEREN = "8710000000092";
  static final String EAN_MEEL = "8710000000061";

  @Autowired private RestTestClient restTestClient;
  @Autowired private RecipeRepository recipes;
  @Autowired private JdbcTemplate jdbc;

  private UUID householdA;
  private String tokenA;

  @BeforeEach
  void setup() {
    householdA = HH_AHolder.HH_A;
    tokenA =
        bearer(
            TestTokens.token(
                UUID.randomUUID().toString(), "USER", householdA, TestTokens.expiresIn()));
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

  private void seedGlobalRecipe(String name, String... eans) {
    recipes.save(
        Recipe.createGlobal(
            UUID.randomUUID(),
            name,
            null,
            2,
            java.util.Arrays.stream(eans)
                .map(ean -> new RecipeIngredient(ean, BigDecimal.ONE, "stuks"))
                .toList(),
            Set.of()));
  }

  @Test
  void availableRanksByCoverage() {
    seedGlobalRecipe("Pannenkoeken", EAN_MELK, EAN_EIEREN); // alles in voorraad
    seedGlobalRecipe("Broodbeleg", EAN_MELK, "8719999999999"); // halve coverage

    String body =
        restTestClient
            .get()
            .uri("/api/recipes/available")
            .header("Authorization", tokenA)
            .header("X-Household-Id", householdA.toString())
            .exchange()
            .expectStatus()
            .isOk()
            .returnResult(String.class)
            .getResponseBody();

    assertThat(body).contains("Pannenkoeken");
    assertThat(body).contains("\"coverage\":1.0");
    // Pannenkoeken (1.0) staat vóór Broodbeleg (0.5).
    assertThat(body.indexOf("Pannenkoeken")).isLessThan(body.indexOf("Broodbeleg"));
  }

  @Test
  void availableMissingOnlyExcludesPartiallyStocked() {
    seedGlobalRecipe("Pannenkoeken", EAN_MELK, EAN_EIEREN);
    seedGlobalRecipe("Broodbeleg", EAN_MELK, "8719999999999");

    String body =
        restTestClient
            .get()
            .uri("/api/recipes/available?missingOnly=true")
            .header("Authorization", tokenA)
            .header("X-Household-Id", householdA.toString())
            .exchange()
            .expectStatus()
            .isOk()
            .returnResult(String.class)
            .getResponseBody();

    assertThat(body).contains("Pannenkoeken");
    assertThat(body).doesNotContain("Broodbeleg");
  }

  @Test
  void availableFiltersAvoidedAllergen() {
    seedGlobalRecipe("Tarwebrood", EAN_MEEL); // allergeen: gluten
    seedGlobalRecipe("Havermout", EAN_MELK);

    String body =
        restTestClient
            .get()
            .uri("/api/recipes/available?avoidAllergen=gluten")
            .header("Authorization", tokenA)
            .header("X-Household-Id", householdA.toString())
            .exchange()
            .expectStatus()
            .isOk()
            .returnResult(String.class)
            .getResponseBody();

    assertThat(body).contains("Havermout");
    assertThat(body).doesNotContain("Tarwebrood");
  }

  @Test
  void generateWithoutLlmReturnsBestExistingRecipeWithMetadata() {
    seedGlobalRecipe("Pannenkoeken", EAN_MELK, EAN_EIEREN); // volledige coverage
    seedGlobalRecipe("Broodbeleg", EAN_MELK, "8719999999999");

    String body =
        restTestClient
            .post()
            .uri("/api/recipes/generate")
            .header("Authorization", tokenA)
            .header("X-Household-Id", householdA.toString())
            .contentType(MediaType.APPLICATION_JSON)
            .body("{}")
            .exchange()
            .expectStatus()
            .isOk()
            .returnResult(String.class)
            .getResponseBody();

    // Default V4: HTTP 200 + metadata (geen 409) + het bestaande beste recept.
    assertThat(body).contains("\"performed\":false");
    assertThat(body).contains("\"reason\":\"no-llm\"");
    assertThat(body).contains("Pannenkoeken");
  }

  @Test
  void generateWithoutAnyRecipeIs404() {
    // Schone catalogus (geen GLOBAL/HOUSEHOLD-recepten).
    String response =
        restTestClient
            .post()
            .uri("/api/recipes/generate")
            .header("Authorization", tokenA)
            .header("X-Household-Id", householdA.toString())
            .contentType(MediaType.APPLICATION_JSON)
            .body("{}")
            .exchange()
            .expectStatus()
            .isNotFound()
            .returnResult(String.class)
            .getResponseBody();

    assertThat(response).contains("\"code\":\"not-found\"");
  }
}
