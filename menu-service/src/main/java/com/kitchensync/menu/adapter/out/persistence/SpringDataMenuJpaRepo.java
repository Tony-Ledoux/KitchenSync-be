package com.kitchensync.menu.adapter.out.persistence;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

/** Spring Data-repository voor MenuEntity. Tenant-scoped queries (householdId). */
public interface SpringDataMenuJpaRepo extends JpaRepository<MenuEntity, UUID> {

  List<MenuEntity> findByHouseholdIdAndWeekStart(UUID householdId, LocalDate weekStart);

  List<MenuEntity> findByHouseholdIdAndWeekStartGreaterThanEqual(
      UUID householdId, LocalDate weekStart);

  /** Recept-id's van menu-items van dit huishouden sinds {@code since} (variatie-scoring §5.2). */
  @Query(
      """
      select mi.recipeId from MenuItemEntity mi
      where mi.menuId in (
        select m.id from MenuEntity m
        where m.householdId = :householdId and m.createdAt >= :since
      )
      """)
  List<UUID> recipeIdsUsedSince(UUID householdId, java.time.Instant since);

  /** Items van dit huishouden sinds {@code since} (via de menu-FK; tenant-scoped). */
  @Query(
      """
      select mi from MenuItemEntity mi
      where mi.menuId in (
        select m.id from MenuEntity m
        where m.householdId = :householdId and m.createdAt >= :since
      )
      """)
  List<MenuItemEntity> itemsUsedSince(UUID householdId, java.time.Instant since);
}
