package com.kitchensync.inventory.domain;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Port voor item-persistentie (spec §3.3). Filtert altijd op householdId (tenant-isolatie,
 * ArchUnit-regel 4).
 */
public interface ItemRepository {

  Item save(Item item);

  Optional<Item> findByIdAndHouseholdId(UUID id, UUID householdId);

  /** Voorraad van één huishouden; optionele filters: locatie, expiringWithin (dagen). */
  List<Item> findInUse(UUID householdId, StorageLocation location, Integer expiringWithinDays);

  /** Items die binnen {@code days} dagen verlopen (expiring-scheduler, spec fase 3). */
  List<Item> findExpiringWithin(int days);

  /** Alle voorraad-items van alle huishoudens (interne API voor shopping-list, spec §4.7). */
  List<Item> findAllInUse();
}
