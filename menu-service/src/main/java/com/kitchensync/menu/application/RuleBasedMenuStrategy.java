package com.kitchensync.menu.application;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.stereotype.Service;

/**
 * Rule-based weekmenu-scoring (spec §5.2): per recept een score op basis van voorraad,
 * verbruik-eerst, dieet-preferenties en variatie, met een hard allergeen/dislike-filter en een
 * diversiteitsregel (max 1× per week). Deterministisch — altijd beschikbaar (fallback, §5.1).
 *
 * <p>Scoring (gewogen conform §5.2):
 *
 * <ul>
 *   <li>−1000 allergeen van aanwezig lid/dependent in ingredienten (hard filter)
 *   <li>−500 "dislike"-tag aanwezig (hard filter)
 *   <li>+30 per ingredient in voorraad (minder inkopen)
 *   <li>+40 per voorraad-item dat binnen 5 dagen vervalt (verbruik-eerst)
 *   <li>+10 per zachte voorkeurstag (bv. KIDS als kind aanwezig)
 *   <li>+15 recept niet in menu van deze maand (variatie)
 * </ul>
 *
 * Selectie: hoogste score per dag + diversiteitsregel (zelfde recept max 1× per week).
 */
@Service
public class RuleBasedMenuStrategy implements MenuGenerationStrategy {

  static final int ALLERGEEN_PENALTY = -1000;
  static final int DISLIKE_PENALTY = -500;
  static final int STOCKED_BONUS = 30;
  static final int EXPIRING_BONUS = 40;
  static final int PREFERENCE_BONUS = 10;
  static final int VARIETY_BONUS = 15;
  static final int EXPIRING_WINDOW_DAYS = 5;
  static final int MAX_USES_PER_WEEK = 1;

  @Override
  public List<DaySelection> select(GenerationContext context) {
    List<RecipeClient.RecipeSummary> candidates = context.recipes();
    if (candidates.isEmpty()) {
      return List.of();
    }

    // Hard filters: presence-profielen (allergenen/dislikes) van aanwezige leden/dependents.
    List<AuthClient.DietProfile> presentProfiles = context.presentProfiles();
    Set<String> allergens = new HashSet<>();
    Set<String> dislikes = new HashSet<>();
    for (AuthClient.DietProfile profile : presentProfiles) {
      allergens.addAll(profile.allergens());
      dislikes.addAll(profile.dislikes());
    }
    // Soft: voorkeuren van ALLE profielen (ook afwezige — een KIDS-tag telt als er een kind is).
    Set<String> softPreferences = new HashSet<>();
    for (AuthClient.DietProfile profile : context.profiles()) {
      softPreferences.addAll(profile.preferences());
    }

    Set<String> stockedEans =
        context.stock().stream()
            .map(InventoryClient.StockItem::ean13)
            .collect(java.util.stream.Collectors.toSet());
    Set<String> expiringEans = new HashSet<>();
    LocalDate today = LocalDate.now();
    for (InventoryClient.StockItem item : context.stock()) {
      if (item.expiresAt() != null
          && !item.expiresAt().isBefore(today)
          && item.expiresAt().isBefore(today.plusDays(EXPIRING_WINDOW_DAYS))) {
        expiringEans.add(item.ean13());
      }
    }

    // Score per recept; recepten met een hard-filter-straf vallen af. Bonuspunten tellen
    // PER DISTINCT EAN (een dubbel ingredient-EAN telt niet dubbel).
    List<Scored> scored = new ArrayList<>();
    for (RecipeClient.RecipeSummary recipe : candidates) {
      int score = 0;
      boolean hardFiltered = false;
      java.util.Set<String> distinctEans = new java.util.HashSet<>(recipe.ingredientEans());
      for (String ean : distinctEans) {
        List<String> eanAllergens = context.allergenLookup().forEan(ean);
        if (eanAllergens.stream().anyMatch(allergens::contains)) {
          score += ALLERGEEN_PENALTY;
          hardFiltered = true;
        }
        if (stockedEans.contains(ean)) {
          score += STOCKED_BONUS;
        }
        if (expiringEans.contains(ean)) {
          score += EXPIRING_BONUS;
        }
      }
      // Dislike op recept-niveau: tag-match (genormaliseerd lowercase) — één keer per recept.
      if (recipe.tags().stream().map(String::toLowerCase).anyMatch(dislikes::contains)) {
        score += DISLIKE_PENALTY;
        hardFiltered = true;
      }
      if (hardFiltered) {
        continue;
      }
      if (recipe.tags().stream().map(String::toLowerCase).anyMatch(softPreferences::contains)) {
        score += PREFERENCE_BONUS;
      }
      if (!context.recentlyUsedRecipeIds().contains(recipe.id())) {
        score += VARIETY_BONUS;
      }
      // mustUse: een recept met een must-use-EAN in de ingredienten krijgt een bonus.
      long mustUseHits = distinctEans.stream().filter(context.mustUseEans()::contains).count();
      score += (int) mustUseHits * STOCKED_BONUS;
      scored.add(new Scored(recipe, score));
    }

    // Selectie: hoogste score per dag; zelfde recept max MAX_USES_PER_WEEK per week.
    List<Scored> ranked =
        scored.stream()
            .sorted(
                Comparator.comparingInt(Scored::score)
                    .reversed()
                    .thenComparing(s -> s.recipe().name()))
            .toList();
    Map<Integer, List<DaySelection.Day>> perDay = new LinkedHashMap<>();
    Set<UUID> used = new HashSet<>();
    // Selectie: één portie per dag (het best scorende recept), over de 7 dagen verspreid.
    // Meer recepten dan dagen → de rest valt af (diversiteitsregel: zelfde recept max 1×).
    for (Scored candidate : ranked) {
      if (perDay.size() >= 7) {
        break;
      }
      for (int day = 1; day <= 7; day++) {
        List<DaySelection.Day> dayList = perDay.computeIfAbsent(day, k -> new ArrayList<>());
        if (!dayList.isEmpty()) {
          continue; // deze dag is al bezet
        }
        if (!used.contains(candidate.recipe().id())) {
          used.add(candidate.recipe().id());
          dayList.add(
              new MenuGenerationStrategy.DaySelection.Day(
                  candidate.recipe().id(), candidate.recipe().servings(), null));
          break;
        }
      }
    }
    return perDay.entrySet().stream()
        .map(e -> new MenuGenerationStrategy.DaySelection(e.getKey(), e.getValue()))
        .sorted(Comparator.comparingInt(MenuGenerationStrategy.DaySelection::dayOfWeek))
        .toList();
  }

  private record Scored(RecipeClient.RecipeSummary recipe, int score) {}
}
