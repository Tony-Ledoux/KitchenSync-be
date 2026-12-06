package com.kitchensync.inventory.domain;

import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

/**
 * Catalogus-product (spec §3.3): EAN-13, bewaarregels per opslaglocatie en het scope-model
 * GLOBAL|PENDING|HOUSEHOLD. Immutable — elke overgang (submit/approve/reject) geeft een nieuw
 * object, zodat een verouderde referentie geen ongeldige overgang kan "herhalen".
 */
public final class Product {

  private final UUID id;
  private final String ean13;
  private final String name;
  private final String category;
  private final String description;
  private final Scope scope;
  private final UUID ownerHouseholdId;
  private final UUID submittedByUserId;
  private final java.time.Instant submittedAt;
  private final String rejectionReason;
  private final List<StorageRule> storageRules;
  private final Set<StorageLocation> forbiddenLocations;
  private final StorageLocation defaultLocation;
  private final UUID forkedFromProductId;
  private final Set<String> allergens;

  private Product(
      UUID id,
      String ean13,
      String name,
      String category,
      String description,
      Scope scope,
      UUID ownerHouseholdId,
      UUID submittedByUserId,
      java.time.Instant submittedAt,
      String rejectionReason,
      List<StorageRule> storageRules,
      Set<StorageLocation> forbiddenLocations,
      StorageLocation defaultLocation,
      UUID forkedFromProductId,
      Set<String> allergens) {
    this.id = id;
    this.ean13 = ean13;
    this.name = name;
    this.category = category;
    this.description = description;
    this.scope = scope;
    this.ownerHouseholdId = ownerHouseholdId;
    this.submittedByUserId = submittedByUserId;
    this.submittedAt = submittedAt;
    this.rejectionReason = rejectionReason;
    this.storageRules = List.copyOf(storageRules);
    this.forbiddenLocations = Set.copyOf(forbiddenLocations);
    this.defaultLocation = defaultLocation;
    this.forkedFromProductId = forkedFromProductId;
    this.allergens = normalizeAllergens(allergens);
  }

  /**
   * Nieuw privé-product (scope=HOUSEHOLD) — POST /api/catalog/products. EAN is optioneel
   * (gebruikersbeslissing slice 3d: minimale DTO); indien opgegeven: 13 cijfers.
   */
  public static Product createHousehold(
      UUID id,
      UUID householdId,
      String ean13,
      String name,
      String category,
      String description,
      List<StorageRule> storageRules,
      Set<StorageLocation> forbiddenLocations,
      StorageLocation defaultLocation) {
    validateEan13Optional(ean13);
    validateDefaults(defaultLocation, forbiddenLocations);
    return new Product(
        id,
        ean13,
        name,
        category,
        description,
        Scope.HOUSEHOLD,
        householdId,
        null,
        null,
        null,
        storageRules,
        forbiddenLocations,
        defaultLocation,
        null,
        java.util.Set.of());
  }

  /** Direct GLOBAL product (catalogus-expansie) — POST /admin/products. */
  public static Product createGlobal(
      UUID id,
      String ean13,
      String name,
      String category,
      String description,
      List<StorageRule> storageRules,
      Set<StorageLocation> forbiddenLocations,
      StorageLocation defaultLocation) {
    validateEan13(ean13);
    validateDefaults(defaultLocation, forbiddenLocations);
    return new Product(
        id,
        ean13,
        name,
        category,
        description,
        Scope.GLOBAL,
        null,
        null,
        null,
        null,
        storageRules,
        forbiddenLocations,
        defaultLocation,
        null,
        java.util.Set.of());
  }

  /**
   * Kopie van een GLOBAL entry → eigen HOUSEHOLD-entry met herkomst (spec §4.3 fork). Bewust ZONDER
   * EAN: een geforkt product is een privé-variant; de EAN hoort bij de GLOBAL-bron
   * (gebruikersbeslissing slice 3d). Daarmee blijft de duplicate-ean-check beperkt tot EAN-dragers
   * en nooit forks elkaar in de weg staan.
   */
  public static Product fork(UUID newId, Product global, UUID householdId) {
    if (global.scope != Scope.GLOBAL) {
      throw new IllegalStateException("Alleen GLOBAL producten kunnen geforkt worden");
    }
    return new Product(
        newId,
        null,
        global.name,
        global.category,
        global.description,
        Scope.HOUSEHOLD,
        householdId,
        null,
        null,
        null,
        global.storageRules,
        global.forbiddenLocations,
        global.defaultLocation,
        global.id,
        global.allergens);
  }

  /** Herconstitueert een bestaand product (uit persistentie). */
  public static Product restore(
      UUID id,
      String ean13,
      String name,
      String category,
      String description,
      Scope scope,
      UUID ownerHouseholdId,
      UUID submittedByUserId,
      java.time.Instant submittedAt,
      String rejectionReason,
      List<StorageRule> storageRules,
      Set<StorageLocation> forbiddenLocations,
      StorageLocation defaultLocation,
      UUID forkedFromProductId,
      Set<String> allergens) {
    return new Product(
        id,
        ean13,
        name,
        category,
        description,
        scope,
        ownerHouseholdId,
        submittedByUserId,
        submittedAt,
        rejectionReason,
        storageRules,
        forbiddenLocations,
        defaultLocation,
        forkedFromProductId,
        allergens);
  }

  /** Indienen ter goedkeuring: HOUSEHOLD → PENDING met audit (spec §4.3). */
  public Product submitForReview(UUID userId) {
    if (scope != Scope.HOUSEHOLD) {
      throw new IllegalStateException("Alleen HOUSEHOLD-producten kunnen ingediend worden");
    }
    return new Product(
        id,
        ean13,
        name,
        category,
        description,
        Scope.PENDING,
        ownerHouseholdId,
        userId,
        java.time.Instant.now(),
        null,
        storageRules,
        forbiddenLocations,
        defaultLocation,
        forkedFromProductId,
        allergens);
  }

  /** Admin-goedkeuring: PENDING → GLOBAL, eigenaar word null; audit blijft bewaard (spec §4.2). */
  public Product approve() {
    if (scope != Scope.PENDING) {
      throw new IllegalStateException("Alleen PENDING producten kunnen goedgekeurd worden");
    }
    return new Product(
        id,
        ean13,
        name,
        category,
        description,
        Scope.GLOBAL,
        null,
        submittedByUserId,
        submittedAt,
        null,
        storageRules,
        forbiddenLocations,
        defaultLocation,
        forkedFromProductId,
        allergens);
  }

  /** Admin-afkeuring: PENDING → HOUSEHOLD + reden (notification → submitter, spec §4.2). */
  public Product reject(String reason) {
    if (scope != Scope.PENDING) {
      throw new IllegalStateException("Alleen PENDING producten kunnen afgewezen worden");
    }
    return new Product(
        id,
        ean13,
        name,
        category,
        description,
        Scope.HOUSEHOLD,
        ownerHouseholdId,
        submittedByUserId,
        submittedAt,
        reason,
        storageRules,
        forbiddenLocations,
        defaultLocation,
        forkedFromProductId,
        allergens);
  }

  /**
   * Effectieve catalogus (spec §3.3): GLOBAL is voor iedereen zichtbaar;HOUSEHOLD/PENDING alleen
   * voor het eigen huishouden.
   */
  public boolean isEffectiveFor(UUID householdId) {
    if (scope == Scope.GLOBAL) {
      return true;
    }
    return Objects.equals(ownerHouseholdId, householdId);
  }

  /** Houdbaarheid (dagen) voor een locatie; leeg als er geen regel voor is. */
  public java.util.OptionalInt shelfLifeDaysFor(StorageLocation location) {
    return storageRules.stream()
        .filter(rule -> rule.location() == location)
        .map(StorageRule::shelfLifeDays)
        .mapToInt(Integer::intValue)
        .findFirst();
  }

  /** Mag dit product op deze locatie bewaard worden? (forbiddenLocations → 422) */
  public boolean canBeStoredAt(StorageLocation location) {
    return !forbiddenLocations.contains(location);
  }

  private static void validateEan13(String ean13) {
    if (ean13 == null || !ean13.matches("\\d{13}")) {
      throw new IllegalArgumentException("EAN-13 bestaat uit 13 cijfers");
    }
  }

  /** EAN is optioneel voor privé-producten (slice 3d): null is ok, anders 13 cijfers. */
  private static void validateEan13Optional(String ean13) {
    if (ean13 != null && !ean13.isBlank() && !ean13.matches("\\d{13}")) {
      throw new IllegalArgumentException("EAN-13 bestaat uit 13 cijfers");
    }
  }

  private static void validateDefaults(
      StorageLocation defaultLocation, Set<StorageLocation> forbiddenLocations) {
    if (defaultLocation == null) {
      throw new IllegalArgumentException("defaultLocation is verplicht");
    }
    if (forbiddenLocations.contains(defaultLocation)) {
      throw new IllegalArgumentException(
          "defaultLocation mag niet in forbiddenLocations staan: " + defaultLocation);
    }
  }

  public UUID id() {
    return id;
  }

  public String ean13() {
    return ean13;
  }

  public String name() {
    return name;
  }

  public String category() {
    return category;
  }

  public String description() {
    return description;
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

  public java.time.Instant submittedAt() {
    return submittedAt;
  }

  public String rejectionReason() {
    return rejectionReason;
  }

  public List<StorageRule> storageRules() {
    return storageRules;
  }

  public Set<StorageLocation> forbiddenLocations() {
    return forbiddenLocations;
  }

  public StorageLocation defaultLocation() {
    return defaultLocation;
  }

  public UUID forkedFromProductId() {
    return forkedFromProductId;
  }

  /**
   * Allergenen (V2, docs/open-questions-fase4-5.md): vrije lowercase-strings (idempoteerd
   * tag-patroon), gebruikt voor het allergeen-filter (spec §4.4) + menu-scoring (fase 5).
   */
  public Set<String> allergens() {
    return allergens;
  }

  /** Allergenen normaliseren: trim + lowercase + dupes eruit (deterministische vergelijking). */
  private static Set<String> normalizeAllergens(Set<String> allergens) {
    if (allergens == null || allergens.isEmpty()) {
      return java.util.Set.of();
    }
    Set<String> normalized = new java.util.LinkedHashSet<>();
    for (String allergen : allergens) {
      if (allergen != null && !allergen.isBlank()) {
        normalized.add(allergen.trim().toLowerCase(java.util.Locale.ROOT));
      }
    }
    return java.util.Set.copyOf(normalized);
  }
}
