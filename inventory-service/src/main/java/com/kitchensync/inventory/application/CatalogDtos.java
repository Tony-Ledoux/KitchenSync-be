package com.kitchensync.inventory.application;

import com.kitchensync.inventory.domain.DiscardReason;
import com.kitchensync.inventory.domain.Scope;
import com.kitchensync.inventory.domain.StorageLocation;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/** DTO's van de catalogus- en items-API's (slice 3d/3e). Records; immutable. */
public final class CatalogDtos {

  private CatalogDtos() {}

  /**
   * POST /api/catalog/products — minimal conform gebruikersbeslissing slice 3d (YAGNI): name +
   * defaultLocation zijn verplicht; ean13, category, description, storageRules en
   * forbiddenLocations zijn optioneel.
   */
  public record CreateHouseholdProductRequest(
      String name,
      String ean13,
      String category,
      String description,
      StorageLocation defaultLocation,
      List<StorageRuleDto> storageRules,
      List<StorageLocation> forbiddenLocations,
      List<String> allergens) {}

  /** Bewaarregel in een request/response (location + shelfLifeDays). */
  public record StorageRuleDto(StorageLocation location, int shelfLifeDays) {}

  /** Product-weergave (list + detail + mutaties). */
  public record ProductResponse(
      UUID id,
      String ean13,
      String name,
      String category,
      String description,
      Scope scope,
      UUID ownerHouseholdId,
      StorageLocation defaultLocation,
      List<StorageRuleDto> storageRules,
      List<StorageLocation> forbiddenLocations,
      UUID submittedByUserId,
      java.time.Instant submittedAt,
      String rejectionReason,
      UUID forkedFromProductId,
      List<String> allergens) {}

  /** Interne lookup (V2): EAN → allergenen voor een recept van dit huishouden. */
  public record ProductAllergens(String ean13, List<String> allergens) {}

  /** Paginatie-huls voor GET /api/catalog/products. */
  public record ProductPage(List<ProductResponse> products, long total, int page, int size) {}

  /** POST /api/items — product- of handmatig item (spec §3.3: productId optioneel). */
  public record CreateItemRequest(
      UUID productId,
      String name,
      BigDecimal quantity,
      String unit,
      StorageLocation location,
      LocalDate expiryDate) {}

  /**
   * PATCH /api/items/{id} — alleen opgegeven velden wijzigen (gebruikersbeslissing 3e: expiryDate
   * mag handmatig overschreven worden; ontbreekt het → herberekenen).
   */
  public record UpdateItemRequest(
      BigDecimal quantity, StorageLocation location, LocalDate expiryDate) {}

  /** POST /api/items/{id}/discard. */
  public record DiscardItemRequest(DiscardReason reason) {}

  /** Item-weergave (GET /api/items + mutaties). */
  public record ItemResponse(
      UUID id,
      UUID householdId,
      UUID productId,
      String name,
      BigDecimal quantity,
      String unit,
      StorageLocation location,
      LocalDate expiryDate,
      java.time.Instant addedAt,
      String status) {}

  /** Afvalhistoriek-record (GET /api/waste). */
  public record DiscardedItemResponse(
      UUID id,
      UUID householdId,
      UUID productId,
      String name,
      BigDecimal quantity,
      String unit,
      DiscardReason reason,
      java.time.Instant discardedAt) {}

  /**
   * GET /api/waste/summary — stats conform gebruikersbeslissing 3f: totaal + per maand + per
   * productcategorie (categorie van het product; handmatige items → "Overig").
   */
  public record WasteSummary(
      long totalCount,
      java.util.Map<String, Long> perMonth,
      java.util.Map<String, Long> perCategory) {}
}
