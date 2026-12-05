package com.kitchensync.inventory.adapter.out.persistence;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.mongodb.repository.MongoRepository;

/** Spring Data-laag onder {@link ItemRepositoryAdapter} (niet direct vanuit application). */
interface SpringDataItemRepo extends MongoRepository<ItemEntity, String> {

  Optional<ItemEntity> findByIdAndHouseholdId(String id, UUID householdId);

  List<ItemEntity> findByHouseholdIdAndStatus(UUID householdId, String status);

  List<ItemEntity> findByStatus(String status);

  List<ItemEntity> findByStatusAndExpiryDateLessThanEqual(String status, LocalDate cutoff);
}
