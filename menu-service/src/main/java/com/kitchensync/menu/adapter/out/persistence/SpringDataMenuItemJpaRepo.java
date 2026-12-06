package com.kitchensync.menu.adapter.out.persistence;

import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

/** Spring Data-repository voor MenuItemEntity. */
public interface SpringDataMenuItemJpaRepo extends JpaRepository<MenuItemEntity, UUID> {

  List<MenuItemEntity> findByMenuIdOrderByDayOfWeekAsc(UUID menuId);

  void deleteByMenuId(UUID menuId);
}
