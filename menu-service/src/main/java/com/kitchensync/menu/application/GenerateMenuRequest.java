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
    return weekStart == null ? WeekStarts.nextMonday() : weekStart;
  }
}

/** Maandag van de komende week (spec §4.5 "dit weekeinde"-patroon; default weekStart). */
final class WeekStarts {
  private WeekStarts() {}

  static LocalDate nextMonday() {
    // TemporalAdjusters.next(MONDAY) geeft de EERSTE volgende maandag (niet vandaag).
    return LocalDate.now()
        .with(java.time.temporal.TemporalAdjusters.next(java.time.DayOfWeek.MONDAY));
  }
}
