package com.kitchensync.inventory.adapter.out.clients;

import com.kitchensync.inventory.application.ExpiringNotifier;
import java.time.LocalDate;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * Stub (fase 3): logt expiring-items. Echte implementatie (fase 5): POST /internal/emails/expiring
 * naar notification-service (digest). Bewust een port + stub: de scheduler kent geen transport
 * (spec §5: LlmClient-patroon, hier hetzelfde voor mail).
 */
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
