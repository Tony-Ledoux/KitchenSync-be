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
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.client.RestTestClient;

/**
 * Slice 4h — interne API's (spec §4.7): GET /internal/recipes?ids=… (receptdetails voor
 * menu-selectie) en /internal/recipes/search?ingredients=… (AI-prompt-context), met
 * X-Internal-Secret-guard. householdId is een query-param (service-to-service) — de lookup filtert
 * op de effectieve catalogus van dat huishouden.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@AutoConfigureRestTestClient
class InternalRecipeApiTest {

  @DynamicPropertySource
  static void properties(DynamicPropertyRegistry registry) {
    MySqlTestSupport.registerDatasourceProperties(registry);
    // JWT-trust-retrofit: recipe decodeert geen RS256 meer — /internal/** gebruikt de
    // X-Internal-Secret-guard (test-yml: recipe.internal.secret).
  }

  @Autowired private RestTestClient restTestClient;
  @Autowired private RecipeRepository recipes;
  @Autowired private JdbcTemplate jdbc;

  private UUID householdA;

  @BeforeEach
  void setup() {
    householdA = UUID.randomUUID();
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

  private UUID seedGlobal(String name, String ean) {
    return recipes
        .save(
            Recipe.createGlobal(
                UUID.randomUUID(),
                name,
                null,
                2,
                List.of(new RecipeIngredient(ean, BigDecimal.ONE, "stuks")),
                Set.of()))
        .id();
  }

  @Test
  void internalRecipesWithoutSecretIs404() {
    String body =
        restTestClient
            .get()
            .uri("/internal/recipes?householdId={hh}&ids={id}", householdA, UUID.randomUUID())
            .exchange()
            .expectStatus()
            .isNotFound()
            .returnResult(String.class)
            .getResponseBody();
    assertThat(body).contains("\"code\":\"internal-forbidden\"");
  }

  @Test
  void internalRecipesWithCorrectSecretReturnIds() {
    UUID id = seedGlobal("Pannenkoeken", "8712345678906");

    String body =
        restTestClient
            .get()
            .uri("/internal/recipes?householdId={hh}&ids={id}", householdA, id)
            .header("X-Internal-Secret", "test-internal-secret")
            .exchange()
            .expectStatus()
            .isOk()
            .returnResult(String.class)
            .getResponseBody();

    assertThat(body).contains("Pannenkoeken");
    assertThat(body).contains("\"productEan13\":\"8712345678906\"");
  }

  @Test
  void internalRecipesSearchByIngredient() {
    seedGlobal("Pannenkoeken", "8712345678906");
    seedGlobal("Bolognese", "8712345678913");

    String body =
        restTestClient
            .get()
            .uri(
                "/internal/recipes/search?householdId={hh}&ingredients={ean}",
                householdA,
                "8712345678906")
            .header("X-Internal-Secret", "test-internal-secret")
            .exchange()
            .expectStatus()
            .isOk()
            .returnResult(String.class)
            .getResponseBody();

    assertThat(body).contains("Pannenkoeken");
    assertThat(body).doesNotContain("Bolognese");
  }

  @Test
  void internalRecipesAreScopedToHousehold() {
    // Eigen recept van huishouden A; huishouden B ziet het NIET (tenant-isolatie).
    recipes.save(
        Recipe.createHousehold(
            UUID.randomUUID(),
            householdA,
            "Prive soep",
            null,
            2,
            List.of(new RecipeIngredient("8712345678906", BigDecimal.ONE, "stuks")),
            Set.of()));

    String body =
        restTestClient
            .get()
            .uri(
                "/internal/recipes?householdId={hh}&ids={id}", UUID.randomUUID(), UUID.randomUUID())
            .header("X-Internal-Secret", "test-internal-secret")
            .exchange()
            .expectStatus()
            .isOk()
            .returnResult(String.class)
            .getResponseBody();

    assertThat(body).isEqualTo("[]");
  }
}
