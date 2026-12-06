package com.kitchensync.recipe.adapter.out.clients;

import static org.assertj.core.api.Assertions.assertThat;

import com.kitchensync.recipe.MySqlTestSupport;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.web.reactive.function.client.WebClient;

/**
 * Wiring-test voor de WebClient-fundering (singleton per downstream-service): de bean bestaat, is
 * één instantie (singleton) en requests worden gebouwd tegen de geconfigureerde base-url.
 * Consumenten (slice 4f: inventory-client voor available-scoring) injecteren deze via
 * constructor-injectie.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.NONE)
class WebClientConfigTest {

  @DynamicPropertySource
  static void datasourceProperties(DynamicPropertyRegistry registry) {
    MySqlTestSupport.registerDatasourceProperties(registry);
    registry.add("recipe.clients.inventory.base-url", () -> "http://inventory-test:9999");
  }

  @Autowired
  @Qualifier("inventoryWebClient")
  private WebClient first;

  @Autowired
  @Qualifier("inventoryWebClient")
  private WebClient second;

  @Test
  void inventoryWebClientIsASingleton() {
    assertThat(first).isNotNull().isSameAs(second);
  }

  @Test
  void requestsAreBuiltAgainstTheConfiguredBaseUrl() {
    // Een ExchangeFilterFunction vóór de (dode) netwerk-laag vangt de gebouwde request af:
    // de URL moet de geconfigureerde base-url + pad zijn.
    AtomicReference<String> capturedUrl = new AtomicReference<>();
    WebClient probe =
        first
            .mutate()
            .filter(
                (request, next) -> {
                  capturedUrl.set(request.url().toString());
                  return next.exchange(request);
                })
            .build();

    probe
        .get()
        .uri("/internal/items?householdId=1")
        .retrieve()
        .bodyToMono(String.class)
        .subscribe(
            body -> {},
            error -> {}); // connection-fout is here irrelevant — de URL is al vastgelegd

    assertThat(capturedUrl.get())
        .isEqualTo("http://inventory-test:9999/internal/items?householdId=1");
  }
}
