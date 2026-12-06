package com.kitchensync.menu.application;

import com.kitchensync.menu.domain.Menu;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/** DTO's van de menu-API (fase 5, spec §4.5). Records; immutable. */
public final class MenuDtos {

  private MenuDtos() {}

  /** Antwoord van generate/next-week/mutaties: het menu + items met receptdetails. */
  public record GeneratedMenu(
      UUID id,
      UUID householdId,
      LocalDate weekStart,
      Menu.Engine engine,
      Instant createdAt,
      List<MenuItemResponse> items) {}

  /** Én dag-portie met receptnaam (ontbrekend recept → name null, item blijft zichtbaar). */
  public record MenuItemResponse(
      UUID id, int dayOfWeek, UUID recipeId, String name, int servings, String note) {}
}
