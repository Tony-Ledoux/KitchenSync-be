package com.kitchensync.inventory.adapter.out.persistence;

import com.kitchensync.inventory.domain.Item;
import com.kitchensync.inventory.domain.ItemRepository;
import com.kitchensync.inventory.domain.ItemStatus;
import com.kitchensync.inventory.domain.StorageLocation;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Component;

/**
 * Adapter: implementeert {@link ItemRepository} op MongoDB. Tenant-isolatie: alle queries filteren
 * op householdId (ArchUnit-regel 4); alleen de interne/shopping-list-paden en de expiring-scheduler
 * zijnhousehold-crossend (expliciet in het port gedocumenteerd).
 */
@Component
class ItemRepositoryAdapter implements ItemRepository {

  private final SpringDataItemRepo repo;

  ItemRepositoryAdapter(SpringDataItemRepo repo) {
    this.repo = repo;
  }

  @Override
  public Item save(Item item) {
    return repo.save(ItemEntity.fromDomain(item)).toDomain();
  }

  @Override
  public Optional<Item> findByIdAndHouseholdId(UUID id, UUID householdId) {
    return repo.findByIdAndHouseholdId(id.toString(), householdId).map(ItemEntity::toDomain);
  }

  @Override
  public List<Item> findInUse(
      UUID householdId, StorageLocation location, Integer expiringWithinDays) {
    List<Item> inUse =
        repo.findByHouseholdIdAndStatus(householdId, ItemStatus.IN_USE.name()).stream()
            .map(ItemEntity::toDomain)
            .toList();
    return inUse.stream()
        .filter(item -> location == null || item.location() == location)
        .filter(
            item ->
                expiringWithinDays == null
                    || item.isExpiringWithin(expiringWithinDays, LocalDate.now()))
        .toList();
  }

  @Override
  public List<Item> findExpiringWithin(int days) {
    LocalDate cutoff = LocalDate.now().plusDays(days);
    return repo.findByStatusAndExpiryDateLessThanEqual(ItemStatus.IN_USE.name(), cutoff).stream()
        .map(ItemEntity::toDomain)
        .toList();
  }

  @Override
  public List<Item> findAllInUse() {
    return repo.findByStatus(ItemStatus.IN_USE.name()).stream().map(ItemEntity::toDomain).toList();
  }
}
