package com.kitchensync.shoppinglist.adapter.out.clients;

import com.kitchensync.shoppinglist.application.InventoryClient;
import java.time.Duration;
import java.time.LocalDate;
import java.util.HashMap;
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
 * Interne routes (spec §4.7): {@code GET /internal/items?householdId=…} (voorraad) en {@code GET
 * /internal/products/allergens?eans=…} — voor de lijst gebruikt shopping-list alleen {@code
 * /internal/items} (EAN + naam); de allergeen-route is hier niet nodig.
 */
@Component
@ConditionalOnProperty(
    name = "shopping-list.clients.inventory.enabled",
    havingValue = "true",
    matchIfMissing = true)
public class HttpInventoryClient implements InventoryClient {

  private final WebClient inventoryWebClient;
  private final String internalSecret;

  public HttpInventoryClient(
      WebClient inventoryWebClient,
      @Value("${shopping-list.clients.inventory.internal-secret:}") String internalSecret) {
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
  public Map<String, String> productNames(List<String> eans, UUID householdId) {
    if (eans.isEmpty()) {
      return Map.of();
    }
    // Eén call per EAN is duur; inventory levert naam+EAN via /internal/items — dus de namen
    // komen uit de voorraad-snapshot. EAN's zonder voorraaditem krijgen de EAN zelf als naam
    // (de app toont dan de EAN; een latere slice kan een product-naam-route toevoegen).
    Map<String, String> names = new HashMap<>();
    for (StockItem item : stock(householdId)) {
      if (eans.contains(item.ean13())) {
        names.putIfAbsent(item.ean13(), item.name());
      }
    }
    return names;
  }

  private static UUID uuidOrNone(Object value) {
    if (value == null || "null".equals(String.valueOf(value))) {
      return null;
    }
    return UUID.fromString(String.valueOf(value));
  }
}
