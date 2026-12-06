package com.kitchensync.shoppinglist.adapter.out.clients;

import com.kitchensync.shoppinglist.application.RecipeClient;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.stereotype.Component;
import org.springframework.web.reactive.function.client.WebClient;

/**
 * Adapter: {@link RecipeClient} via de singleton {@code recipeWebClient} (AGENTS §8.47). Interne
 * route (spec §4.7): {@code GET /internal/recipes?ids=…&householdId=…} (receptdetails incl.
 * ingredient-EAN's) — de lijst-filter "menu − voorraad" rekent met deze EAN's.
 */
@Component
@ConditionalOnProperty(
    name = "shopping-list.clients.recipe.enabled",
    havingValue = "true",
    matchIfMissing = true)
public class HttpRecipeClient implements RecipeClient {

  private final WebClient recipeWebClient;
  private final String internalSecret;

  public HttpRecipeClient(
      WebClient recipeWebClient,
      @Value("${shopping-list.clients.recipe.internal-secret:}") String internalSecret) {
    this.recipeWebClient = recipeWebClient;
    this.internalSecret = internalSecret;
  }

  @Override
  @SuppressWarnings("unchecked")
  public List<String> ingredientEans(UUID recipeId, UUID householdId) {
    List<Map<String, Object>> result =
        recipeWebClient
            .get()
            .uri(
                uri ->
                    uri.path("/internal/recipes")
                        .queryParam("ids", recipeId)
                        .queryParam("householdId", householdId)
                        .build())
            .header("X-Internal-Secret", internalSecret)
            .retrieve()
            .bodyToFlux(new ParameterizedTypeReference<Map<String, Object>>() {})
            .collectList()
            .block(Duration.ofSeconds(10));
    if (result == null || result.isEmpty()) {
      return List.of();
    }
    Object ingredients = result.getFirst().get("ingredients");
    if (ingredients instanceof List<?> list) {
      return list.stream()
          .map(
              ingredient ->
                  ingredient instanceof Map<?, ?> map
                      ? String.valueOf(map.get("productEan13"))
                      : String.valueOf(ingredient))
          .toList();
    }
    return List.of();
  }
}
