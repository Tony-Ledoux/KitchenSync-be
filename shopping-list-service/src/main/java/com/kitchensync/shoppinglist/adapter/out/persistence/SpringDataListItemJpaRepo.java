package com.kitchensync.shoppinglist.adapter.out.persistence;

import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

/** Spring Data-repository voor ListItemEntity. */
public interface SpringDataListItemJpaRepo extends JpaRepository<ListItemEntity, UUID> {

  List<ListItemEntity> findByListIdOrderByNameAsc(UUID listId);

  void deleteByListId(UUID listId);
}
