package com.kitchensync.inventory.adapter.in;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.kitchensync.inventory.adapter.out.ExpiringScheduler;
import com.kitchensync.inventory.application.ExpiringNotifier;
import com.kitchensync.inventory.domain.Item;
import com.kitchensync.inventory.domain.ItemRepository;
import com.kitchensync.inventory.domain.Product;
import com.kitchensync.inventory.domain.StorageLocation;
import com.kitchensync.inventory.domain.StorageRule;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/**
 * Slice 3h — expiring-scheduler: pure eenheid, geen Spring. Bewijst: alleen items binnen het
 * venster worden gemeld, per item één notifier-call, en een leeg venster meldt niets.
 */
class ExpiringSchedulerTest {

  private static final UUID HH = UUID.randomUUID();

  @Test
  void notifiesOnePerExpiringItem() {
    ItemRepository items = mock(ItemRepository.class);
    ExpiringNotifier notifier = mock(ExpiringNotifier.class);
    ExpiringScheduler scheduler = new ExpiringScheduler(items, notifier, 3);

    Product kipfilet =
        Product.createHousehold(
            UUID.randomUUID(),
            HH,
            "5411188117297",
            "Kipfilet",
            "Vlees",
            null,
            List.of(new StorageRule(StorageLocation.FRIDGE, 3)),
            java.util.Set.of(),
            StorageLocation.FRIDGE);
    Item expiring =
        Item.create(
            UUID.randomUUID(),
            HH,
            kipfilet,
            BigDecimal.ONE,
            "kg",
            StorageLocation.FRIDGE,
            LocalDate.now());
    when(items.findExpiringWithin(3)).thenReturn(List.of(expiring));

    scheduler.notifyExpiringItems();

    verify(notifier, times(1)).notifyExpiring(eq(HH), eq("Kipfilet"), any(LocalDate.class));
  }

  @Test
  void emptyWindowNotifiesNothing() {
    ItemRepository items = mock(ItemRepository.class);
    ExpiringNotifier notifier = mock(ExpiringNotifier.class);
    ExpiringScheduler scheduler = new ExpiringScheduler(items, notifier, 3);
    when(items.findExpiringWithin(3)).thenReturn(List.of());

    scheduler.notifyExpiringItems();

    verify(notifier, never()).notifyExpiring(any(), any(), any());
  }

  @Test
  void windowDaysIsConfigurable() {
    ItemRepository items = mock(ItemRepository.class);
    ExpiringNotifier notifier = mock(ExpiringNotifier.class);
    ExpiringScheduler scheduler = new ExpiringScheduler(items, notifier, 7);
    when(items.findExpiringWithin(7)).thenReturn(List.of());

    scheduler.notifyExpiringItems();

    verify(items).findExpiringWithin(7);
    assertThat(scheduler).isNotNull();
  }
}
