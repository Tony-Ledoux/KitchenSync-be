package com.kitchensync.shoppinglist.adapter.out.persistence;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

/** Spring Data-repository voor ShoppingListEntity. Tenant-scoped queries (householdId). */
public interface SpringDataShoppingListJpaRepo extends JpaRepository<ShoppingListEntity, UUID> {

  List<ShoppingListEntity> findByHouseholdIdAndWeekStart(UUID householdId, LocalDate weekStart);
}
