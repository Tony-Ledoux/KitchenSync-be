package com.kitchensync.menu.adapter.out.clients;

import com.kitchensync.menu.application.InventoryClient;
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

/**
 * Adapter: {@link InventoryClient} via de singleton {@code inventoryWebClient} (AGENTS §8.47).
 * Interne routes (spec §4.7): {@code GET /internal/items?householdId=…} (voorraad + expiryDate) en
 * {@code GET /internal/products/allergens?eans=…&householdId=…} (allergeen-filter, default V2).
 */
@Component
@ConditionalOnProperty(
    name = "menu.clients.inventory.enabled",
    havingValue = "true",
    matchIfMissing = true)
public class HttpInventoryClient implements InventoryClient {

  private final WebClient inventoryWebClient;
  private final String internalSecret;

  public HttpInventoryClient(
      WebClient inventoryWebClient,
      @Value("${menu.clients.inventory.internal-secret:}") String internalSecret) {
    this.inventoryWebClient = inventoryWebClient;
    this.internalSecret = internalSecret;
  }

  @Override
  public List<StockItem> stock(UUID householdId) {
    List<Map<String, Object>> items =
        inventoryWebClient
            .get()
            .uri(uri -> uri.path("/internal/items").queryParam("householdId", householdId).build())
            .header("X-Internal-Secret", internalSecret)
            .retrieve()
            .bodyToFlux(new ParameterizedTypeReference<Map<String, Object>>() {})
            .collectList()
            .block(Duration.ofSeconds(10));
    if (items == null) {
      return List.of();
    }
    return items.stream()
        .map(
            item ->
                new StockItem(
                    uuidOrNone(item.get("id")),
                    String.valueOf(item.get("ean13")),
                    String.valueOf(item.get("name")),
                    item.get("expiryDate") == null
                        ? null
                        : LocalDate.parse(String.valueOf(item.get("expiryDate")))))
        .toList();
  }

  @Override
  public Map<String, List<String>> allergensForEans(List<String> eans, UUID householdId) {
    if (eans.isEmpty()) {
      return Map.of();
    }
    List<Map<String, Object>> result =
        inventoryWebClient
            .get()
            .uri(
                uri ->
                    uri.path("/internal/products/allergens")
                        .queryParam("eans", eans.toArray(String[]::new))
                        .queryParam("householdId", householdId)
                        .build())
            .header("X-Internal-Secret", internalSecret)
            .retrieve()
            .bodyToFlux(new ParameterizedTypeReference<Map<String, Object>>() {})
            .collectList()
            .block(Duration.ofSeconds(10));
    if (result == null) {
      return Map.of();
    }
    Map<String, List<String>> map = new java.util.HashMap<>();
    for (Map<String, Object> entry : result) {
      String ean = String.valueOf(entry.get("ean13"));
      Object allergens = entry.get("allergens");
      if (allergens instanceof List<?> list) {
        map.put(ean, list.stream().map(String::valueOf).toList());
      } else {
        map.put(ean, List.of());
      }
    }
    return map;
  }

  private static UUID uuidOrNone(Object value) {
    if (value == null || "null".equals(String.valueOf(value))) {
      return null;
    }
    return UUID.fromString(String.valueOf(value));
  }
}
