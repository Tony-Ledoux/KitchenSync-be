package com.kitchensync.menu.application;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/**
 * Input voor {@code POST /api/menus/generate} (spec §4.5): wie is er aanwezig deze week, wat moet
 * er op, en welke engine. {@code presentMemberIds}/{@code presentDependentIds} komen per request
 * (de app weet wie er is); {@code mustUseItemIds} = "verbruik eerst"-items.
 */
public record GenerateMenuRequest(
    LocalDate weekStart,
    List<UUID> presentMemberIds,
    List<UUID> presentDependentIds,
    List<UUID> mustUseItemIds,
    String engine) {

  /** Default-engine als de request er geen opgeeft: auto (spec §5.1). */
  public String effectiveEngine() {
    return engine == null || engine.isBlank() ? "auto" : engine;
  }

  public LocalDate effectiveWeekStart() {
    return weekStart == null ? WeekStarts.thisWeekStart() : weekStart;
  }
}

/**
 * Maandag van de (huidige) week — dezelfde semantiek als de shopping-list-default en {@code
 * nextWeek} (gebruikersbeslissing dec 2026, AGENTS §8.58): de eerdere {@code nextMonday()}- default
 * (maandag van de KOMENDE week) gaf een week-mismatch met de shopping-list-lookup {@code
 * /internal/menus/active} (404 → lijst-generatie faalde).
 */
final class WeekStarts {
  private WeekStarts() {}

  static LocalDate thisWeekStart() {
    return LocalDate.now()
        .with(java.time.temporal.TemporalAdjusters.previousOrSame(java.time.DayOfWeek.MONDAY));
  }
}
