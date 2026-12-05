package com.kitchensync.inventory.adapter.out.persistence;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.data.mongodb.repository.MongoRepository;

/**
 * Spring Data-laag onder {@link DiscardHistoryRepositoryAdapter} (niet direct vanuit application).
 */
interface SpringDataDiscardHistoryRepo extends MongoRepository<DiscardHistoryEntity, String> {

  List<DiscardHistoryEntity> findByHouseholdId(UUID householdId);

  List<DiscardHistoryEntity> findByHouseholdIdAndDiscardedAtAfter(UUID householdId, Instant since);
}
