package com.kitchensync.shoppinglist.adapter.out.clients;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.reactive.function.client.WebClient;

/**
 * Singleton {@link WebClient}'s per downstream-service (patroon recipe/menu {@code
 * WebClientConfig}, AGENTS §8.47): menu (actief weekmenu, V13/V17) en inventory (voorraad +
 * productnamen). De {@code X-Internal-Secret}-header hoort per-request in de client-adapter, niet
 * in deze config.
 */
@Configuration
public class WebClientConfig {

  @Bean
  public WebClient menuWebClient(
      @Value("${shopping-list.clients.menu.base-url:http://menu-service:8083}")
          String menuBaseUrl) {
    return WebClient.builder().baseUrl(menuBaseUrl).build();
  }

  @Bean
  public WebClient inventoryWebClient(
      @Value("${shopping-list.clients.inventory.base-url:http://inventory-service:8081}")
          String inventoryBaseUrl) {
    return WebClient.builder().baseUrl(inventoryBaseUrl).build();
  }

  @Bean
  public WebClient recipeWebClient(
      @Value("${shopping-list.clients.recipe.base-url:http://recipe-service:8082}")
          String recipeBaseUrl) {
    return WebClient.builder().baseUrl(recipeBaseUrl).build();
  }
}
