package com.kitchensync.menu.adapter.out.persistence;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.util.UUID;

/** JPA-entity voor {@code menu_items} (spec §3.5). FK naar menus (ON DELETE CASCADE). */
@Entity
@Table(name = "menu_items")
public class MenuItemEntity {

  @Id
  @Column(name = "id", nullable = false)
  private UUID id;

  @Column(name = "menu_id", nullable = false)
  private UUID menuId;

  @Column(name = "day_of_week", nullable = false)
  private int dayOfWeek;

  @Column(name = "recipe_id", nullable = false)
  private UUID recipeId;

  @Column(name = "servings", nullable = false)
  private int servings;

  @Column(name = "note", length = 500)
  private String note;

  protected MenuItemEntity() {}

  public MenuItemEntity(
      UUID id, UUID menuId, int dayOfWeek, UUID recipeId, int servings, String note) {
    this.id = id;
    this.menuId = menuId;
    this.dayOfWeek = dayOfWeek;
    this.recipeId = recipeId;
    this.servings = servings;
    this.note = note;
  }

  public UUID getId() {
    return id;
  }

  public UUID getMenuId() {
    return menuId;
  }

  public int getDayOfWeek() {
    return dayOfWeek;
  }

  public UUID getRecipeId() {
    return recipeId;
  }

  public int getServings() {
    return servings;
  }

  public String getNote() {
    return note;
  }
}
