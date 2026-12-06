package com.kitchensync.shoppinglist.adapter.out.clients;

import com.kitchensync.shoppinglist.application.MenuClient;
import java.time.Duration;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.stereotype.Component;
import org.springframework.web.reactive.function.client.WebClient;
import org.springframework.web.reactive.function.client.WebClientResponseException;

/**
 * Adapter: {@link MenuClient} via de singleton {@code menuWebClient} (AGENTS §8.47). Interne route
 * (spec §4.7 + V17): {@code GET /internal/menus/active?householdId=…&weekStart=…} met
 * X-Internal-Secret per-request (secret-guard op menu-service).
 */
@Component
@ConditionalOnProperty(
    name = "shopping-list.clients.menu.enabled",
    havingValue = "true",
    matchIfMissing = true)
public class HttpMenuClient implements MenuClient {

  private final WebClient menuWebClient;
  private final String internalSecret;

  public HttpMenuClient(
      WebClient menuWebClient,
      @Value("${shopping-list.clients.menu.internal-secret:}") String internalSecret) {
    this.menuWebClient = menuWebClient;
    this.internalSecret = internalSecret;
  }

  @Override
  @SuppressWarnings("unchecked")
  public ActiveMenu activeMenu(UUID householdId, LocalDate weekStart) {
    Map<String, Object> result;
    try {
      result =
          menuWebClient
              .get()
              .uri(
                  uri ->
                      uri.path("/internal/menus/active")
                          .queryParam("householdId", householdId)
                          .queryParam("weekStart", weekStart)
                          .build())
              .header("X-Internal-Secret", internalSecret)
              .retrieve()
              .bodyToMono(new ParameterizedTypeReference<Map<String, Object>>() {})
              .block(Duration.ofSeconds(10));
    } catch (WebClientResponseException.NotFound e) {
      // Geen actief menu voor deze week (spec §4.6): 404 → null (generate geeft dan
      // 409 no-menu-for-week). Vóór de fix gooide deze 404 door als 500.
      return null;
    }
    if (result == null
        || result.get("id") == null
        || "null".equals(String.valueOf(result.get("id")))) {
      return null;
    }
    List<UUID> recipeIds =
        result.get("recipeIds") instanceof List<?> list
            ? list.stream().map(v -> UUID.fromString(String.valueOf(v))).toList()
            : List.of();
    return new ActiveMenu(UUID.fromString(String.valueOf(result.get("id"))), weekStart, recipeIds);
  }
}
