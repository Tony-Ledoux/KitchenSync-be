package com.kitchensync.menu.adapter.out.clients;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.reactive.function.client.WebClient;

/**
 * Singleton {@link WebClient}'s per downstream-service (patroon recipe-service {@code
 * WebClientConfig}, AGENTS §8.47): auth (dieetprofielen, §4.7), recipe (recepten voor selectie) en
 * inventory (voorraad + allergeen-data). De {@code X-Internal-Secret}-header hoort per-request in
 * de client-adapter, niet in deze config.
 */
@Configuration
public class WebClientConfig {

  @Bean
  public WebClient authWebClient(
      @Value("${menu.clients.auth.base-url:http://auth-service:8080}") String authBaseUrl) {
    return WebClient.builder().baseUrl(authBaseUrl).build();
  }

  @Bean
  public WebClient recipeWebClient(
      @Value("${menu.clients.recipe.base-url:http://recipe-service:8082}") String recipeBaseUrl) {
    return WebClient.builder().baseUrl(recipeBaseUrl).build();
  }

  @Bean
  public WebClient inventoryWebClient(
      @Value("${menu.clients.inventory.base-url:http://inventory-service:8081}")
          String inventoryBaseUrl) {
    return WebClient.builder().baseUrl(inventoryBaseUrl).build();
  }
}
