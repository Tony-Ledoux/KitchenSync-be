package com.kitchensync.inventory.adapter.out.persistence;

import com.kitchensync.inventory.domain.DiscardHistoryRepository;
import com.kitchensync.inventory.domain.DiscardedItem;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Component;

/** Adapter: implementeert {@link DiscardHistoryRepository} op MongoDB. */
@Component
class DiscardHistoryRepositoryAdapter implements DiscardHistoryRepository {

  private final SpringDataDiscardHistoryRepo repo;

  DiscardHistoryRepositoryAdapter(SpringDataDiscardHistoryRepo repo) {
    this.repo = repo;
  }

  @Override
  public DiscardedItem save(DiscardedItem record) {
    return repo.save(DiscardHistoryEntity.fromDomain(record)).toDomain();
  }

  @Override
  public List<DiscardedItem> findByHouseholdId(UUID householdId, Instant from, Instant to) {
    return repo.findByHouseholdId(householdId).stream()
        .map(DiscardHistoryEntity::toDomain)
        .filter(d -> from == null || !d.discardedAt().isBefore(from))
        .filter(d -> to == null || !d.discardedAt().isAfter(to))
        .toList();
  }

  @Override
  public List<DiscardedItem> findByHouseholdIdSince(UUID householdId, Instant since) {
    return repo.findByHouseholdIdAndDiscardedAtAfter(householdId, since).stream()
        .map(DiscardHistoryEntity::toDomain)
        .toList();
  }
}
