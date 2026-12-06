package com.kitchensync.shoppinglist.adapter.out.persistence;

import com.kitchensync.shoppinglist.domain.ShoppingList;
import com.kitchensync.shoppinglist.domain.ShoppingListRepository;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Adapter: implementeert het domein-port {@link ShoppingListRepository} op Spring Data/JPA.
 * Tenant-isolatie: élke query filtert op {@code householdId} (ArchUnit + isolatietest, AGENTS
 * §8.5-patroon).
 */
@Component
public class JpaShoppingListRepositoryAdapter implements ShoppingListRepository {

  private final SpringDataShoppingListJpaRepo lists;
  private final SpringDataListItemJpaRepo items;

  public JpaShoppingListRepositoryAdapter(
      SpringDataShoppingListJpaRepo lists, SpringDataListItemJpaRepo items) {
    this.lists = lists;
    this.items = items;
  }

  @Override
  @Transactional
  public ShoppingList save(ShoppingList list) {
    ShoppingListEntity entity =
        lists.save(
            new ShoppingListEntity(
                list.id(),
                list.householdId(),
                list.weekStart(),
                list.status(),
                list.generatedFromMenuId(),
                list.createdAt()));
    // Items vervangen (mutation via use-case: nieuw aggregate met nieuwe item-lijst).
    items.deleteByListId(entity.getId());
    List<ListItemEntity> savedItems =
        items.saveAll(
            list.items().stream()
                .map(
                    item ->
                        new ListItemEntity(
                            item.id(),
                            entity.getId(),
                            item.name(),
                            item.quantity(),
                            item.unit(),
                            item.source(),
                            item.productEan13(),
                            item.checkedOff(),
                            item.checkedBy(),
                            item.checkedAt()))
                .toList());
    return toDomain(entity, savedItems);
  }

  @Override
  @Transactional(readOnly = true)
  public Optional<ShoppingList> findById(UUID id, UUID householdId) {
    return lists
        .findById(id)
        .filter(entity -> entity.getHouseholdId().equals(householdId))
        .map(entity -> toDomain(entity, items.findByListIdOrderByNameAsc(entity.getId())));
  }

  @Override
  @Transactional(readOnly = true)
  public Optional<ShoppingList> findByHouseholdAndWeekStart(UUID householdId, LocalDate weekStart) {
    return lists.findByHouseholdIdAndWeekStart(householdId, weekStart).stream()
        .findFirst()
        .map(entity -> toDomain(entity, items.findByListIdOrderByNameAsc(entity.getId())));
  }

  @Override
  @Transactional
  public void delete(UUID id, UUID householdId) {
    lists
        .findById(id)
        .filter(entity -> entity.getHouseholdId().equals(householdId))
        .ifPresent(entity -> lists.delete(entity));
  }

  private ShoppingList toDomain(ShoppingListEntity entity, List<ListItemEntity> itemEntities) {
    List<ShoppingList.ListItem> itemRecords =
        itemEntities.stream()
            .map(
                item ->
                    new ShoppingList.ListItem(
                        item.getId(),
                        item.getListId(),
                        item.getName(),
                        item.getQuantity(),
                        item.getUnit(),
                        item.getSource(),
                        item.getProductEan13(),
                        item.isCheckedOff(),
                        item.getCheckedBy(),
                        item.getCheckedAt()))
            .toList();
    return new ShoppingList(
        entity.getId(),
        entity.getHouseholdId(),
        entity.getWeekStart(),
        entity.getStatus(),
        entity.getGeneratedFromMenuId(),
        entity.getCreatedAt(),
        itemRecords);
  }
}
