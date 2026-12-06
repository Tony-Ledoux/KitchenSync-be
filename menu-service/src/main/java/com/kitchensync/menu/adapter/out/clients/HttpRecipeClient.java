package com.kitchensync.menu.adapter.out.clients;

import com.kitchensync.menu.application.RecipeClient;
import java.time.Duration;
import java.util.List;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.stereotype.Component;
import org.springframework.web.reactive.function.client.WebClient;

/**
 * Adapter: {@link RecipeClient} via de singleton {@code recipeWebClient} (AGENTS §8.47). Interne
 * route (spec §4.7): {@code GET /internal/recipes/all?householdId=…} (hele effectieve catalogus; de
 * search-route zonder filter deed hetzelfde maar was voor AI-context gebouwd).
 */
@Component
@ConditionalOnProperty(
    name = "menu.clients.recipe.enabled",
    havingValue = "true",
    matchIfMissing = true)
public class HttpRecipeClient implements RecipeClient {

  private final WebClient recipeWebClient;
  private final String internalSecret;

  public HttpRecipeClient(
      WebClient recipeWebClient,
      @Value("${menu.clients.recipe.internal-secret:}") String internalSecret) {
    this.recipeWebClient = recipeWebClient;
    this.internalSecret = internalSecret;
  }

  @Override
  @SuppressWarnings("unchecked")
  public List<RecipeSummary> effectiveRecipes(UUID householdId) {
    List<java.util.Map<String, Object>> result =
        recipeWebClient
            .get()
            .uri(
                uri ->
                    uri.path("/internal/recipes/all")
                        .queryParam("householdId", householdId)
                        .build())
            .header("X-Internal-Secret", internalSecret)
            .retrieve()
            .bodyToFlux(new ParameterizedTypeReference<java.util.Map<String, Object>>() {})
            .collectList()
            .block(Duration.ofSeconds(10));
    if (result == null) {
      return List.of();
    }
    return result.stream()
        .map(
            entry ->
                new RecipeSummary(
                    UUID.fromString(String.valueOf(entry.get("id"))),
                    String.valueOf(entry.get("name")),
                    ingredientEans(entry.get("ingredients")),
                    stringList(entry.get("tags")),
                    entry.get("servings") instanceof Number n ? n.intValue() : null))
        .toList();
  }

  private static List<String> ingredientEans(Object ingredients) {
    if (ingredients instanceof List<?> list) {
      return list.stream()
          .map(
              ingredient ->
                  ingredient instanceof java.util.Map<?, ?> map
                      ? String.valueOf(map.get("productEan13"))
                      : String.valueOf(ingredient))
          .toList();
    }
    return List.of();
  }

  private static List<String> stringList(Object value) {
    if (value instanceof List<?> list) {
      return list.stream().map(String::valueOf).toList();
    }
    return List.of();
  }
}
