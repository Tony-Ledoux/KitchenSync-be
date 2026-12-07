package com.kitchensync.recipe.adapter.out;

import static org.assertj.core.api.Assertions.assertThat;

import com.kitchensync.recipe.MySqlTestSupport;
import com.kitchensync.recipe.domain.Recipe;
import com.kitchensync.recipe.domain.RecipeRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

/**
 * Slice 4j — seed-runner (default V6: eigen gegenereerde set, precedent 3j): laadt 25 GLOBAL
 * recepten uit seed/global-recipes.json en is idempotent (tweede run = geen duplicates). Seeding
 * staat default UIT (recipe.seed.enabled=false) — deze test zette hem aan
 * via @DynamicPropertySource.
 */
@SpringBootTest
class SeedRecipeRunnerTest {

  @DynamicPropertySource
  static void properties(DynamicPropertyRegistry registry) {
    MySqlTestSupport.registerDatasourceProperties(registry);
    registry.add("recipe.seed.enabled", () -> "true");
  }

  @Autowired SeedRecipeRunner runner;
  @Autowired RecipeRepository recipes;
  @Autowired JdbcTemplate jdbc;

  @BeforeEach
  void clean() {
    // De gedeelde Testcontainers-MySQL overleeft testklassen (FK-volgorde: kind-tabellen
    // eerst) — schone slate vóór elke test.
    jdbc.execute("DELETE FROM ratings");
    jdbc.execute("DELETE FROM recipe_ingredients");
    jdbc.execute("DELETE FROM recipe_tags");
    jdbc.execute("DELETE FROM recipes");
  }

  @AfterEach
  void cleanAfter() {
    // OOK ná elke test opruimen (AGENTS §8.48): de seeds zijn COMMMITTED (geen
    // rollback) en de container is gedeeld — zonder cleanup leken 25 GLOBAL
    // recepten door naar RecipeRepositoryAdapterTest (CI-testorde verschild van
    // lokaal; gemeten: "expected: 0L but was: 25L").
    jdbc.execute("DELETE FROM ratings");
    jdbc.execute("DELETE FROM recipe_ingredients");
    jdbc.execute("DELETE FROM recipe_tags");
    jdbc.execute("DELETE FROM recipes");
  }

  @Test
  void seedsLoadAndSecondRunDoesNotDuplicate() throws Exception {
    runner.run(null);
    assertThat(recipes.findAll()).hasSize(25);

    runner.run(null);
    assertThat(recipes.findAll()).hasSize(25);
  }

  @Test
  void seedsAreGlobalAndHaveIngredients() {
    recipes.findAll().forEach(r -> recipes.save(r));

    for (Recipe recipe : recipes.findAll()) {
      assertThat(recipe.scope())
          .as("seed-recept %s is GLOBAL", recipe.name())
          .isEqualTo(com.kitchensync.recipe.domain.Scope.GLOBAL);
      assertThat(recipe.ingredients()).isNotEmpty();
      assertThat(recipe.id()).isNotNull();
    }
  }
}
