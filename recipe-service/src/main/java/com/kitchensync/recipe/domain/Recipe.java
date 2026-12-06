package com.kitchensync.recipe.domain;

import java.time.Instant;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

/**
 * Recept (spec §3.4): naam, porties, ingredienten (EAN-referenties naar de productcatalogus), tags
 * en het scope-model GLOBAL|PENDING|HOUSEHOLD. Immutable — elke overgang
 * (submit/approve/reject/update) geeft een nieuw object, zodat een verouderde referentie geen
 * ongeldige overgang kan "herhalen" (patroon inventory {@code Product}).
 */
public final class Recipe {

  private final UUID id;
  private final String name;
  private final String description;
  private final int servings;
  private final boolean aiGenerated;
  private final Scope scope;
  private final UUID ownerHouseholdId;
  private final UUID submittedByUserId;
  private final Instant submittedAt;
  private final String rejectionReason;
  private final UUID forkedFromRecipeId;
  private final List<RecipeIngredient> ingredients;
  private final Set<String> tags;

  private Recipe(
      UUID id,
      String name,
      String description,
      int servings,
      boolean aiGenerated,
      Scope scope,
      UUID ownerHouseholdId,
      UUID submittedByUserId,
      Instant submittedAt,
      String rejectionReason,
      UUID forkedFromRecipeId,
      List<RecipeIngredient> ingredients,
      Set<String> tags) {
    this.id = id;
    this.name = name;
    this.description = description;
    this.servings = servings;
    this.aiGenerated = aiGenerated;
    this.scope = scope;
    this.ownerHouseholdId = ownerHouseholdId;
    this.submittedByUserId = submittedByUserId;
    this.submittedAt = submittedAt;
    this.rejectionReason = rejectionReason;
    this.forkedFromRecipeId = forkedFromRecipeId;
    this.ingredients = List.copyOf(ingredients);
    validateNoDuplicateProducts(this.ingredients);
    this.tags = Set.copyOf(tags);
  }

  /**
   * Nieuw handmatig recept (scope=HOUSEHOLD, {@code is_ai_generated=false}) — POST /api/recipes
   * (spec §4.4). Tags worden genormaliseerd (trim + uppercase) zodat filters deterministisch zijn.
   */
  public static Recipe createHousehold(
      UUID id,
      UUID householdId,
      String name,
      String description,
      int servings,
      List<RecipeIngredient> ingredients,
      Set<String> tags) {
    return new Recipe(
        id,
        validateName(name),
        description,
        validateServings(servings),
        false,
        Scope.HOUSEHOLD,
        householdId,
        null,
        null,
        null,
        null,
        ingredients,
        normalizeTags(tags));
  }

  /**
   * AI-gegenereerd recept (scope=HOUSEHOLD, {@code is_ai_generated=true}) — POST
   * /api/recipes/generate (spec §4.4/§5.3).
   */
  public static Recipe createAiGenerated(
      UUID id,
      UUID householdId,
      String name,
      String description,
      int servings,
      List<RecipeIngredient> ingredients,
      Set<String> tags) {
    return new Recipe(
        id,
        validateName(name),
        description,
        validateServings(servings),
        true,
        Scope.HOUSEHOLD,
        householdId,
        null,
        null,
        null,
        null,
        ingredients,
        normalizeTags(tags));
  }

  /** Direct GLOBAL recept (catalogus-expansie) — POST /admin/recipes (spec §4.2). */
  public static Recipe createGlobal(
      UUID id,
      String name,
      String description,
      int servings,
      List<RecipeIngredient> ingredients,
      Set<String> tags) {
    return new Recipe(
        id,
        validateName(name),
        description,
        validateServings(servings),
        false,
        Scope.GLOBAL,
        null,
        null,
        null,
        null,
        null,
        ingredients,
        normalizeTags(tags));
  }

  /**
   * Kopie van een GLOBAL recept → eigen HOUSEHOLD-entry met herkomst (spec §4.4 fork). De {@code
   * aiGenerated}-herkomst blijft bewaard: een fork van een AI-recept is er nog steeds een
   * AI-afgeleide variant.
   */
  public static Recipe fork(UUID newId, Recipe global, UUID householdId) {
    if (global.scope != Scope.GLOBAL) {
      throw new IllegalStateException("Alleen GLOBAL recepten kunnen geforkt worden");
    }
    return new Recipe(
        newId,
        global.name,
        global.description,
        global.servings,
        global.aiGenerated,
        Scope.HOUSEHOLD,
        householdId,
        null,
        null,
        null,
        global.id,
        global.ingredients,
        global.tags);
  }

  /** Herconstitueert een bestaand recept (uit persistentie). */
  public static Recipe restore(
      UUID id,
      String name,
      String description,
      int servings,
      boolean aiGenerated,
      Scope scope,
      UUID ownerHouseholdId,
      UUID submittedByUserId,
      Instant submittedAt,
      String rejectionReason,
      UUID forkedFromRecipeId,
      List<RecipeIngredient> ingredients,
      Set<String> tags) {
    return new Recipe(
        id,
        name,
        description,
        servings,
        aiGenerated,
        scope,
        ownerHouseholdId,
        submittedByUserId,
        submittedAt,
        rejectionReason,
        forkedFromRecipeId,
        ingredients,
        tags);
  }

  /**
   * Admin-wijziging van een GLOBAL recept (PUT /admin/recipes/{id}, spec §4.2). Bewust beperkt tot
   * GLOBAL: het eigen-huishouden-edit-paden (PUT /api/recipes/{id}) bestaat niet in de spec —
   * toevoegen wanneer een use-case het vraagt (ontwerpschuld, zie handoff fase 4).
   */
  public Recipe update(
      String name,
      String description,
      int servings,
      List<RecipeIngredient> ingredients,
      Set<String> tags) {
    if (scope != Scope.GLOBAL) {
      throw new IllegalStateException("Alleen GLOBAL recepten kunnen door admin gewijzigd worden");
    }
    return copyWith(
        scope,
        ownerHouseholdId,
        submittedByUserId,
        submittedAt,
        rejectionReason,
        validateName(name),
        description,
        validateServings(servings),
        ingredients,
        normalizeTags(tags));
  }

  /** Indienen ter goedkeuring: HOUSEHOLD → PENDING met audit (spec §4.4). */
  public Recipe submitForReview(UUID userId) {
    if (scope != Scope.HOUSEHOLD) {
      throw new IllegalStateException("Alleen HOUSEHOLD-recepten kunnen ingediend worden");
    }
    return copyWith(
        Scope.PENDING,
        ownerHouseholdId,
        userId,
        Instant.now(),
        null,
        name,
        description,
        servings,
        ingredients,
        tags);
  }

  /** Admin-goedkeuring: PENDING → GLOBAL, eigenaar word null; audit blijft bewaard (spec §4.2). */
  public Recipe approve() {
    if (scope != Scope.PENDING) {
      throw new IllegalStateException("Alleen PENDING recepten kunnen goedgekeurd worden");
    }
    return copyWith(
        Scope.GLOBAL,
        null,
        submittedByUserId,
        submittedAt,
        null,
        name,
        description,
        servings,
        ingredients,
        tags);
  }

  /** Admin-afkeuring: PENDING → HOUSEHOLD + reden (notification → submitter, spec §4.2). */
  public Recipe reject(String reason) {
    if (scope != Scope.PENDING) {
      throw new IllegalStateException("Alleen PENDING recepten kunnen afgewezen worden");
    }
    return copyWith(
        Scope.HOUSEHOLD,
        ownerHouseholdId,
        submittedByUserId,
        submittedAt,
        reason,
        name,
        description,
        servings,
        ingredients,
        tags);
  }

  /**
   * Effectieve catalogus (spec §3.4): GLOBAL is voor iedereen zichtbaar; HOUSEHOLD/PENDING alleen
   * voor het eigen huishouden.
   */
  public boolean isEffectiveFor(UUID householdId) {
    if (scope == Scope.GLOBAL) {
      return true;
    }
    return Objects.equals(ownerHouseholdId, householdId);
  }

  private Recipe copyWith(
      Scope newScope,
      UUID newOwnerHouseholdId,
      UUID newSubmittedByUserId,
      Instant newSubmittedAt,
      String newRejectionReason,
      String newName,
      String newDescription,
      int newServings,
      List<RecipeIngredient> newIngredients,
      Set<String> newTags) {
    return new Recipe(
        id,
        newName,
        newDescription,
        newServings,
        aiGenerated,
        newScope,
        newOwnerHouseholdId,
        newSubmittedByUserId,
        newSubmittedAt,
        newRejectionReason,
        forkedFromRecipeId,
        newIngredients,
        newTags);
  }

  private static String validateName(String name) {
    if (name == null || name.isBlank()) {
      throw new IllegalArgumentException("name is verplicht");
    }
    return name;
  }

  /**
   * Één keer per product per recept (EAN-uniek): dezelfde DB-invariant als de PK van
   * recipe_ingredients (slice 4b) — vroeg afvangen geeft een schone 400 i.p.v. een
   * constraint-violation op de save.
   */
  private static void validateNoDuplicateProducts(List<RecipeIngredient> ingredients) {
    long distinct = ingredients.stream().map(RecipeIngredient::productEan13).distinct().count();
    if (distinct != ingredients.size()) {
      throw new IllegalArgumentException(
          "Een recept mag elk product (EAN) maximaal één keer gebruiken");
    }
  }

  private static int validateServings(int servings) {
    if (servings < 1) {
      throw new IllegalArgumentException("servings moet minimaal 1 zijn");
    }
    return servings;
  }

  /** Tags: trim + uppercase, blanco's weg, dupes eruit (deterministische filters/scoring). */
  private static Set<String> normalizeTags(Set<String> tags) {
    Set<String> normalized = new LinkedHashSet<>();
    for (String tag : tags) {
      if (tag != null && !tag.isBlank()) {
        normalized.add(tag.trim().toUpperCase(Locale.ROOT));
      }
    }
    return normalized;
  }

  public UUID id() {
    return id;
  }

  public String name() {
    return name;
  }

  public String description() {
    return description;
  }

  public int servings() {
    return servings;
  }

  public boolean aiGenerated() {
    return aiGenerated;
  }

  public Scope scope() {
    return scope;
  }

  public UUID ownerHouseholdId() {
    return ownerHouseholdId;
  }

  public UUID submittedByUserId() {
    return submittedByUserId;
  }

  public Instant submittedAt() {
    return submittedAt;
  }

  public String rejectionReason() {
    return rejectionReason;
  }

  public UUID forkedFromRecipeId() {
    return forkedFromRecipeId;
  }

  public List<RecipeIngredient> ingredients() {
    return ingredients;
  }

  public Set<String> tags() {
    return tags;
  }
}
