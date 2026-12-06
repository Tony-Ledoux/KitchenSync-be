package com.kitchensync.menu.adapter.out.persistence;

import com.kitchensync.menu.domain.Menu;
import com.kitchensync.menu.domain.MenuRepository;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Adapter: implementeert het domein-port {@link MenuRepository} op Spring Data/JPA.
 * Tenant-isolatie: élke query filtert op {@code householdId} (ArchUnit + isolatietest, AGENTS
 * §8.5-patroon).
 */
@Component
public class JpaMenuRepositoryAdapter implements MenuRepository {

  private final SpringDataMenuJpaRepo menus;
  private final SpringDataMenuItemJpaRepo items;

  public JpaMenuRepositoryAdapter(SpringDataMenuJpaRepo menus, SpringDataMenuItemJpaRepo items) {
    this.menus = menus;
    this.items = items;
  }

  @Override
  @Transactional
  public Menu save(Menu menu) {
    MenuEntity entity =
        menus.save(
            new MenuEntity(
                menu.id(), menu.householdId(), menu.weekStart(), menu.engine(), menu.createdAt()));
    // Items vervangen (mutation via use-case: nieuw aggregate met nieuwe item-lijst).
    items.deleteByMenuId(entity.getId());
    List<MenuItemEntity> savedItems =
        items.saveAll(
            menu.items().stream()
                .map(
                    item ->
                        new MenuItemEntity(
                            item.id(),
                            entity.getId(),
                            item.dayOfWeek(),
                            item.recipeId(),
                            item.servings(),
                            item.note()))
                .toList());
    return toDomain(entity, savedItems);
  }

  @Override
  @Transactional(readOnly = true)
  public Optional<Menu> findById(UUID id, UUID householdId) {
    return menus
        .findById(id)
        .filter(entity -> entity.getHouseholdId().equals(householdId))
        .map(entity -> toDomain(entity, items.findByMenuIdOrderByDayOfWeekAsc(entity.getId())));
  }

  @Override
  @Transactional(readOnly = true)
  public Optional<Menu> findByHouseholdAndWeekStart(UUID householdId, LocalDate weekStart) {
    return menus.findByHouseholdIdAndWeekStart(householdId, weekStart).stream()
        .findFirst()
        .map(entity -> toDomain(entity, items.findByMenuIdOrderByDayOfWeekAsc(entity.getId())));
  }

  @Override
  @Transactional(readOnly = true)
  public List<UUID> recipeIdsUsedThisMonth(UUID householdId) {
    return menus.itemsUsedSince(householdId, Instant.now().minusSeconds(30L * 24 * 3600)).stream()
        .map(MenuItemEntity::getRecipeId)
        .distinct()
        .toList();
  }

  @Override
  @Transactional
  public void delete(UUID id, UUID householdId) {
    menus
        .findById(id)
        .filter(entity -> entity.getHouseholdId().equals(householdId))
        .ifPresent(entity -> menus.delete(entity));
  }

  private Menu toDomain(MenuEntity entity, List<MenuItemEntity> itemEntities) {
    List<Menu.MenuItem> itemRecords =
        itemEntities.stream()
            .map(
                item ->
                    new Menu.MenuItem(
                        item.getId(),
                        item.getMenuId(),
                        item.getDayOfWeek(),
                        item.getRecipeId(),
                        item.getServings(),
                        item.getNote()))
            .toList();
    return new Menu(
        entity.getId(),
        entity.getHouseholdId(),
        entity.getWeekStart(),
        entity.getEngine(),
        entity.getCreatedAt(),
        itemRecords);
  }
}
