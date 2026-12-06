package com.kitchensync.menu.adapter.in;

import com.kitchensync.menu.application.MenuUseCases;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Interne API (spec §4.7 + V17): {@code GET /internal/menus/active?householdId=…&weekStart=…} — het
 * actieve weekmenu (id + week-start + recipe-id's) voor de shopping-list-generatie (fase 5).
 * householdId/weekStart zijn query-params (service-to-service, geen user-context).
 *
 * <p>Geen JWT hier: de guard is {@link InternalSecretFilter} (X-Internal-Secret). Tenant-isolatie:
 * de lookup filtert op het opgegeven huishouden.
 */
@RestController
@RequestMapping("/internal/menus")
public class InternalMenuController {

  private final MenuUseCases useCases;

  public InternalMenuController(MenuUseCases useCases) {
    this.useCases = useCases;
  }

  /**
   * Het actieve menu voor {@code weekStart} (default: maandag van deze week); 404 als er geen is
   * (de shopping-list-client maps dit naar null → generate geeft dan 409 no-menu-for-week).
   */
  @GetMapping("/active")
  public ResponseEntity<ActiveMenuResponse> active(
      @RequestParam UUID householdId, @RequestParam(required = false) LocalDate weekStart) {
    LocalDate effective =
        weekStart != null
            ? weekStart
            : LocalDate.now()
                .with(
                    java.time.temporal.TemporalAdjusters.previousOrSame(
                        java.time.DayOfWeek.MONDAY));
    return useCases
        .activeMenu(householdId, effective)
        .map(
            menu ->
                ResponseEntity.ok(
                    new ActiveMenuResponse(
                        menu.id(),
                        menu.weekStart(),
                        menu.items().stream()
                            .map(com.kitchensync.menu.domain.Menu.MenuItem::recipeId)
                            .distinct()
                            .toList())))
        .orElseGet(ResponseEntity.notFound()::build);
  }

  /** Read-model: actief menu met de recipe-id's erin. */
  public record ActiveMenuResponse(UUID id, LocalDate weekStart, List<UUID> recipeIds) {}
}
