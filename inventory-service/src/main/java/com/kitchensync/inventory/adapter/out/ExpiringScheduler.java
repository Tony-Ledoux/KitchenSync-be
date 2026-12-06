package com.kitchensync.inventory.adapter.out;

import com.kitchensync.inventory.application.ExpiringNotifier;
import com.kitchensync.inventory.domain.Item;
import com.kitchensync.inventory.domain.ItemRepository;
import java.time.LocalDate;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Expiring-scheduler (slice 3h, gebruikersbeslissing): dagelijks 06:00, venster 3 dagen vooruit.
 * Per expiring item: {@link ExpiringNotifier}-melding (fase 3: log-stub; fase 5:
 * notification-digest). {@code inventory.expiring.window-days} + cron zijn configureerbaar (env
 * {@code EXPIRING_WINDOW_DAYS} / {@code EXPIRING_CRON}).
 */
@Component
public class ExpiringScheduler {

  private static final Logger log = LoggerFactory.getLogger(ExpiringScheduler.class);

  private final ItemRepository items;
  private final ExpiringNotifier notifier;
  private final int windowDays;

  public ExpiringScheduler(
      ItemRepository items,
      ExpiringNotifier notifier,
      @Value("${inventory.expiring.window-days:3}") int windowDays) {
    this.items = items;
    this.notifier = notifier;
    this.windowDays = windowDays;
  }

  /** Dagelijks 06:00 (config: inventory.expiring.cron, default 0 0 6 * * *). */
  @Scheduled(cron = "${inventory.expiring.cron:0 0 6 * * *}")
  public void notifyExpiringItems() {
    LocalDate today = LocalDate.now();
    List<Item> expiring = items.findExpiringWithin(windowDays);
    for (Item item : expiring) {
      notifier.notifyExpiring(item.householdId(), item.name(), item.expiryDate());
    }
    if (!expiring.isEmpty()) {
      log.info("Expiring-scheduler: {} items binnen {} dagen", expiring.size(), windowDays);
    }
  }
}
