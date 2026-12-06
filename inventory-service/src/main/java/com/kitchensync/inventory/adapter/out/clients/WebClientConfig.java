package com.kitchensync.inventory.adapter.out.clients;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.reactive.function.client.WebClient;

/**
 * Singleton {@link WebClient}'s per downstream-service (patroon recipe/menu, AGENTS §8.47):
 * inventory heeft (fase 5) alleen de notification-service nodig (expiring-digest +
 * submission/notificatie-mails, V12: best-effort — een mail-fout logt en blokkeert de hoofdflow
 * niet).
 *
 * <p>De {@code X-Internal-Secret}-header hoort per-request in de client-adapter, niet in deze
 * config.
 */
@Configuration
public class WebClientConfig {

  @Bean
  public WebClient notificationWebClient(
      @Value("${inventory.clients.notification.base-url:http://notification-service:8086}")
          String notificationBaseUrl) {
    return WebClient.builder().baseUrl(notificationBaseUrl).build();
  }
}
