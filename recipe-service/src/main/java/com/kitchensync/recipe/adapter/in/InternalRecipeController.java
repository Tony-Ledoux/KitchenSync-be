package com.kitchensync.recipe.adapter.in;

import com.kitchensync.recipe.application.RecipeDtos.RecipeResponse;
import com.kitchensync.recipe.application.RecipeUseCases;
import java.util.List;
import java.util.UUID;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Interne API (spec §4.7 + slice 4h): {@code GET /internal/recipes?ids=…} (receptdetails incl.
 * ingredienten voor menu-selectie), {@code GET /internal/recipes/all?householdId=…} (hele
 * effectieve catalogus, fase 5 menu-scoring) en {@code GET /internal/recipes/search?ingredients=…}
 * (catalogus-search voor AI-prompt-context).
 *
 * <p>Geen JWT hier: de guard is {@link InternalSecretFilter} (X-Internal-Secret). houseHoldId is
 * een query-param (service-to-service, geen user-context) — de lookup filtert op de EFFECTIEVE
 * catalogus van dat huishouden (tenant-isolatie). {@code ingredients} is een herhaalbare of
 * komma-gescheiden query-param (EAN's).
 */
@RestController
@RequestMapping("/internal/recipes")
public class InternalRecipeController {

  private final RecipeUseCases useCases;

  public InternalRecipeController(RecipeUseCases useCases) {
    this.useCases = useCases;
  }

  /** Receptdetails op id's; ontbrekende id's worden weggelaten (geen 404 per id). */
  @GetMapping
  public List<RecipeResponse> byIds(@RequestParam List<UUID> ids, @RequestParam UUID householdId) {
    return useCases.listEffective(householdId, null, null, 0, 500).recipes().stream()
        .filter(r -> ids.contains(r.id()))
        .toList();
  }

  /**
   * Alle effectieve recepten van het huishouden (menu-scoring, fase 5: de hele catalogus zonder
   * ingredient-filter). Zelfde tenant-scoping als {@link #byIds}.
   */
  @GetMapping("/all")
  public List<RecipeResponse> all(@RequestParam UUID householdId) {
    return useCases.listEffective(householdId, null, null, 0, 500).recipes();
  }

  /**
   * Zoek op ingredient-EAN's: recepten die ÉÉN van de opgegeven ingredienten bevatten (voor
   * AI-prompt-context; menu-scoring komt in fase 5).
   */
  @GetMapping("/search")
  public List<RecipeResponse> search(
      @RequestParam(name = "ingredients", required = false) List<String> ingredients,
      @RequestParam UUID householdId) {
    List<RecipeResponse> all = useCases.listEffective(householdId, null, null, 0, 500).recipes();
    if (ingredients == null || ingredients.isEmpty()) {
      return all;
    }
    return all.stream()
        .filter(r -> r.ingredients().stream().anyMatch(i -> ingredients.contains(i.productEan13())))
        .toList();
  }
}
