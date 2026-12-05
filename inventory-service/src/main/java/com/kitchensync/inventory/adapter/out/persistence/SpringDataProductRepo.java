package com.kitchensync.inventory.adapter.out.persistence;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Pageable;
import org.springframework.data.mongodb.repository.MongoRepository;

/** Spring Data-laag onder {@link ProductRepositoryAdapter} (niet direct vanuit application). */
interface SpringDataProductRepo extends MongoRepository<ProductEntity, String> {

  Optional<ProductEntity> findByEan13AndScopeAndOwnerHouseholdId(
      String ean13, String scope, UUID ownerHouseholdId);

  Optional<ProductEntity> findByEan13AndOwnerHouseholdId(String ean13, UUID ownerHouseholdId);

  List<ProductEntity> findByScope(String scope, Pageable pageable);

  List<ProductEntity> findByScopeAndOwnerHouseholdId(
      String scope, UUID householdId, Pageable pageable);

  List<ProductEntity> findByNameContainingIgnoreCaseOrEan13(
      String name, String ean13, Pageable pageable);

  long countByScope(String scope);

  long countByScopeAndOwnerHouseholdId(String scope, UUID householdId);
}
