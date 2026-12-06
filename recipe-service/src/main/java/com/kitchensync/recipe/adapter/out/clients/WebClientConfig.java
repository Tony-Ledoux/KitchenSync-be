package com.kitchensync.recipe.adapter.out.clients;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.reactive.function.client.WebClient;

/**
 * Singleton {@link WebClient}'s per downstream-service (spec §4.7 service-to-service). Eén bean per
 * doel-service met diens eigen base-url, geïnjecteerd (constructor-injectie) in de client-adapters
 * in deze package — adapters zelf blijven dun en testbaar (stub-base in tests).
 *
 * <p>recipe-service praat (fase 4) met inventory-service ({@code /internal/items} voor de
 * available-scoring, slice 4f) en (fase 5, V12) met notification-service (submission/reject-mails;
 * best-effort — een mail-fout logt en blokkeert de admin-flow niet). Fase-5-services (menu,
 * shopping-list) hebben hun eigen WebClientConfig met dezelfde vorm — de app is servlet-MVC; {@code
 * spring-webflux} is hier alleen de WebClient-library, geen reactive server.
 *
 * <p>De {@code X-Internal-Secret}-header hoort niet in deze config maar per-request in de
 * adapter-die de interne route aanroept (één WebClient kan zowel interne als niet-interne calls
 * doen; de secret is een concern van de interne calls).
 */
@Configuration
public class WebClientConfig {

  /** WebClient voor inventory-service (interne API's: /internal/items, spec §4.7). */
  @Bean
  public WebClient inventoryWebClient(
      @Value("${recipe.clients.inventory.base-url:http://inventory-service:8081}")
          String inventoryBaseUrl) {
    return WebClient.builder().baseUrl(inventoryBaseUrl).build();
  }

  /** WebClient voor notification-service (interne mail-API, fase 5 V12: best-effort). */
  @Bean
  public WebClient notificationWebClient(
      @Value("${recipe.clients.notification.base-url:http://notification-service:8086}")
          String notificationBaseUrl) {
    return WebClient.builder().baseUrl(notificationBaseUrl).build();
  }
}
