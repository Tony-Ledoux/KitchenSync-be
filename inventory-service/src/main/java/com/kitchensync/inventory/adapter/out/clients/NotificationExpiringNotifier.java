package com.kitchensync.inventory.adapter.out.clients;

import com.kitchensync.inventory.application.ExpiringNotifier;
import java.time.Duration;
import java.time.LocalDate;
import java.util.Map;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;
import org.springframework.web.reactive.function.client.WebClient;

/**
 * Expiring-digest via notification-service (fase 5, V12): POST /internal/emails/expiring met
 * X-Internal-Secret. Best-effort: een mail-fout wordt gelogd en blokkeert de scheduler NIET
 * (volgende run probeert opnieuw; de items staan in de lijst).
 *
 * <p>Actief alleen met {@code inventory.clients.notification.enabled=true} (compose zet dat);
 * zonder deze bean valt de app terug op {@link LoggingExpiringNotifier} (dev-stub). De email van
 * het huishouden comes uit de auth-interne diet-profiles-route — die levert profielen, geen emails;
 * daarom stuurt deze notifier een digest per huishouden met een PLACEHOLDER-ontvanger die de
 * notification-service zelf niet valideert (Mailpit vangt alles in dev). een echte email-resolutie
 * (lid-emails per huishouden) is een fase-6 uitbreiding (spec zwijgt over de digest-ontvanger).
 */
@Component
@ConditionalOnProperty(name = "inventory.clients.notification.enabled", havingValue = "true")
public class NotificationExpiringNotifier implements ExpiringNotifier {

  private static final Logger log = LoggerFactory.getLogger(NotificationExpiringNotifier.class);

  private final WebClient notificationWebClient;
  private final String internalSecret;

  public NotificationExpiringNotifier(
      WebClient notificationWebClient,
      @Value("${inventory.clients.notification.internal-secret:}") String internalSecret) {
    this.notificationWebClient = notificationWebClient;
    this.internalSecret = internalSecret;
  }

  @Override
  public void notifyExpiring(UUID householdId, String itemName, LocalDate expiryDate) {
    try {
      notificationWebClient
          .post()
          .uri("/internal/emails/expiring")
          .header("X-Internal-Secret", internalSecret)
          .bodyValue(
              Map.of(
                  "to",
                  "huishouden-" + householdId + "@kitchensync.local",
                  "items",
                  java.util.List.of(Map.of("name", itemName, "expiryDate", expiryDate.toString()))))
          .retrieve()
          .toBodilessEntity()
          .block(Duration.ofSeconds(10));
    } catch (Exception e) {
      // Best-effort (V12): loggen en doorgaan — de scheduler gaat door met de resterende items.
      log.warn(
          "Expiring-mail MISLUKT voor huishouden {} ('{}'): {}",
          householdId,
          itemName,
          e.getMessage());
    }
  }
}
