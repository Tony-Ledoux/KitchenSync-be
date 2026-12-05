package com.kitchensync.inventory.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/**
 * Pure domein-tests voor DiscardedItem (UBL §2): historiek-record met reden — bron van GET
 * /api/waste/summary, nooit gecast (§5.4).
 */
class DiscardedItemTest {

  @Test
  void recordKeepsAllFieldsIncludingReason() {
    Instant now = Instant.parse("2026-12-05T10:00:00Z");
    UUID householdId = UUID.randomUUID();
    UUID productId = UUID.randomUUID();

    DiscardedItem record =
        new DiscardedItem(
            UUID.randomUUID(),
            householdId,
            productId,
            "Kipfilet",
            new BigDecimal("0.5"),
            "kg",
            DiscardReason.EXPIRED,
            now);

    assertThat(record.householdId()).isEqualTo(householdId);
    assertThat(record.productId()).isEqualTo(productId);
    assertThat(record.name()).isEqualTo("Kipfilet");
    assertThat(record.quantity()).isEqualByComparingTo("0.5");
    assertThat(record.unit()).isEqualTo("kg");
    assertThat(record.reason()).isEqualTo(DiscardReason.EXPIRED);
    assertThat(record.discardedAt()).isEqualTo(now);
  }

  @Test
  void reasonHasThreeValues() {
    assertThat(DiscardReason.values())
        .containsExactlyInAnyOrder(
            DiscardReason.EXPIRED, DiscardReason.SPOILED, DiscardReason.OTHER);
  }
}
