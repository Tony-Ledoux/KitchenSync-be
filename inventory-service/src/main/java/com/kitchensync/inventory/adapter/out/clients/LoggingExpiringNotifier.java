package com.kitchensync.inventory.adapter.out.clients;

import com.kitchensync.inventory.application.ExpiringNotifier;
import java.time.LocalDate;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * Stub (fase 3): logt expiring-items. Actief wanneer de notification-client UIT staat (tests /
 * dev-zonder-notification-service); compose zet {@code inventory.clients.notification.enabled=true}
 * → dan wint {@link NotificationExpiringNotifier} (V12: best-effort mail via notification-service).
 */
@org.springframework.boot.autoconfigure.condition.ConditionalOnProperty(
    name = "inventory.clients.notification.enabled",
    havingValue = "false",
    matchIfMissing = true)
@Component
public class LoggingExpiringNotifier implements ExpiringNotifier {

  private static final Logger log = LoggerFactory.getLogger(LoggingExpiringNotifier.class);

  @Override
  public void notifyExpiring(UUID householdId, String itemName, LocalDate expiryDate) {
    log.info(
        "EXPIRING (stub): huishouden {} — '{}' verloopt op {} (notification-digest komt fase 5)",
        householdId,
        itemName,
        expiryDate);
  }
}
