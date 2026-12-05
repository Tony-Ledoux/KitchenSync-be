package com.kitchensync.inventory.domain;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * Port voor afvalhistoriek-persistentie (spec §3.3). Filtert altijd op householdId
 * (tenant-isolatie). Stats (GET /api/waste/summary) zijn aggregaten — nooit gecast (§5.4).
 */
public interface DiscardHistoryRepository {

  DiscardedItem save(DiscardedItem record);

  List<DiscardedItem> findByHouseholdId(UUID householdId, Instant from, Instant to);

  /** Records na een tijdstip — basis voor waste-summary (totaal, per maand, per categorie). */
  List<DiscardedItem> findByHouseholdIdSince(UUID householdId, Instant since);
}
