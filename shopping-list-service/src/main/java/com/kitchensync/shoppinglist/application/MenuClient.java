package com.kitchensync.shoppinglist.application;

import java.util.List;
import java.util.UUID;

/**
 * Poort naar menu-service (fase 5, directe REST — geen broker, AGENTS §2). Levert het actieve
 * weekmenu (id + week-start + recipe-id's) voor de lijst-generatie (spec §4.6 "auto uit dit-weeks
 * menu − voorraad", default V13); de menu-interne route is secret-guarded (X-Internal-Secret). Stub
 * in tests.
 */
public interface MenuClient {

  /** Het actieve menu van deze week (null als er geen is). */
  ActiveMenu activeMenu(UUID householdId, java.time.LocalDate weekStart);

  /** Read-model: het actieve menu (id + week-start + de recepten erin). */
  record ActiveMenu(UUID menuId, java.time.LocalDate weekStart, List<UUID> recipeIds) {}
}
