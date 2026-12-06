package com.kitchensync.recipe.adapter.out;

import com.kitchensync.recipe.domain.Recipe;
import com.kitchensync.recipe.domain.RecipeIngredient;
import com.kitchensync.recipe.domain.RecipeRepository;
import java.io.InputStream;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/**
 * Seed-runner (fase 4j): laadt {@code seed/global-recipes.json} als GLOBAL recepten. Idempotent:
 * bestaande receptnamen (case-insensitive) worden overgeslagen.
 *
 * <p>Aan/uit via {@code recipe.seed.enabled} (default false; compose zet {@code
 * SEED_RECIPES=true}). Default uit zodat Testcontainers-tests geen seeds krijgen die hun asserts
 * verstoren. Parsing via JsonNode (Boot 4 = Jackson 3: {@code tools.jackson.*}, AGENTS §8.9) —
 * bewust geen databind-records met annotations.
 */
@Component
@ConditionalOnProperty(name = "recipe.seed.enabled", havingValue = "true")
@Order(10)
public class SeedRecipeRunner implements ApplicationRunner {

  private static final Logger log = LoggerFactory.getLogger(SeedRecipeRunner.class);
  private static final String SEED_RESOURCE = "seed/global-recipes.json";

  private final RecipeRepository recipes;

  public SeedRecipeRunner(RecipeRepository recipes) {
    this.recipes = recipes;
  }

  @Override
  public void run(ApplicationArguments args) throws Exception {
    List<JsonNode> seeds = readSeeds();
    // Naam-set voor de idempotent-check (tenant-vrij: de seed-runner draait als service,
    // niet als user — findAll() dekt alle bestaande recepten).
    Set<String> existingNames = new LinkedHashSet<>();
    for (Recipe recipe : recipes.findAll()) {
      existingNames.add(recipe.name().toLowerCase());
    }
    int created = 0;
    int skipped = 0;
    for (JsonNode seed : seeds) {
      String name = seed.path("name").asString();
      if (existingNames.contains(name.toLowerCase())) {
        skipped++;
        continue;
      }
      List<RecipeIngredient> ingredients = new ArrayList<>();
      seed.path("ingredients")
          .forEach(
              i ->
                  ingredients.add(
                      new RecipeIngredient(
                          i.path("productEan13").asString(),
                          new BigDecimal(i.path("quantity").asString()),
                          i.path("unit").asString())));
      Set<String> tags = new LinkedHashSet<>();
      seed.path("tags").forEach(t -> tags.add(t.asString()));
      recipes.save(
          Recipe.createGlobal(
              UUID.randomUUID(),
              name,
              seed.path("description").asString(),
              seed.path("servings").asInt(),
              ingredients,
              tags));
      created++;
    }
    log.info("Seed: {} GLOBAL recepten geladen, {} overgeslagen (al aanwezig)", created, skipped);
  }

  private List<JsonNode> readSeeds() throws Exception {
    try (InputStream in = getClass().getClassLoader().getResourceAsStream(SEED_RESOURCE)) {
      if (in == null) {
        throw new IllegalStateException("Seed-resource ontbreekt: " + SEED_RESOURCE);
      }
      String json = new String(in.readAllBytes(), StandardCharsets.UTF_8);
      ObjectMapper mapper = new ObjectMapper();
      JsonNode root = mapper.readTree(json);
      List<JsonNode> seeds = new ArrayList<>();
      root.forEach(seeds::add);
      return seeds;
    }
  }
}
