package com.kitchensync.inventory.application;

import com.kitchensync.inventory.application.CatalogDtos.CreateHouseholdProductRequest;
import com.kitchensync.inventory.application.CatalogDtos.ProductAllergens;
import com.kitchensync.inventory.application.CatalogDtos.ProductPage;
import com.kitchensync.inventory.application.CatalogDtos.ProductResponse;
import com.kitchensync.inventory.application.CatalogDtos.StorageRuleDto;
import com.kitchensync.inventory.domain.Product;
import com.kitchensync.inventory.domain.ProductRepository;
import com.kitchensync.inventory.domain.Scope;
import com.kitchensync.inventory.domain.StorageLocation;
import com.kitchensync.inventory.domain.StorageRule;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import org.springframework.stereotype.Service;

/**
 * Use-cases voor de catalogus-API (spec §4.3 + gebruikersbeslissingen slice 3d):
 *
 * <ul>
 *   <li>effectieve catalogus (GLOBAL + eigen) met filters/paginatie
 *   <li>aanmaken privé-product (minimale DTO; 409 bij dubbele EAN binnen de effectieve catalogus)
 *   <li>submit-for-review (HOUSEHOLD → PENDING)
 *   <li>fork: GLOBAL → eigen HOUSEHOLD-entry ZONDER EAN (EAN hoort bij de bron); 409 als het
 *       huishouden de fork al heeft (forkedFromProductId-check)
 * </ul>
 */
@Service
public class CatalogUseCases {

  private final ProductRepository products;

  public CatalogUseCases(ProductRepository products) {
    this.products = products;
  }

  // --- Queries ---

  public ProductPage listEffective(
      UUID householdId, String search, String category, Scope scope, int page, int size) {
    List<ProductResponse> pageContent =
        products.findEffective(householdId, search, category, scope, page, size).stream()
            .map(CatalogUseCases::toResponse)
            .toList();
    long total = products.countEffective(householdId, search, category, scope);
    return new ProductPage(pageContent, total, page, size);
  }

  public ProductResponse getByEan13(String ean13, UUID householdId) {
    return products
        .findEffectiveByEan13(ean13, householdId)
        .map(CatalogUseCases::toResponse)
        .orElseThrow(
            () ->
                new CatalogApiException(
                    "Product met EAN " + ean13 + " niet gevonden in de catalogus",
                    CatalogApiException.Code.NOT_FOUND,
                    404));
  }

  /**
   * Interne lookup (V2, docs/open-questions-fase4-5.md): allergeen-filter voor de recepten-API —
   * per effectieve EAN van dit huishouden de allergenen; ontbrekende EAN's (bv. niet in de
   * catalogus) worden weggelaten.
   */
  public List<ProductAllergens> allergensForEans(List<String> eans, UUID householdId) {
    if (eans == null || eans.isEmpty()) {
      return List.of();
    }
    List<ProductAllergens> result = new java.util.ArrayList<>();
    for (String ean : eans) {
      products
          .findEffectiveByEan13(ean, householdId)
          .ifPresent(p -> result.add(new ProductAllergens(ean, List.copyOf(p.allergens()))));
    }
    return result;
  }

  // --- Mutaties ---

  /** POST /api/catalog/products: nieuw privé-product. Dubbele EAN → 409 (gebruikersbeslissing). */
  public ProductResponse createHousehold(UUID householdId, CreateHouseholdProductRequest request) {
    validateCreateRequest(request);
    if (request.ean13() != null && !request.ean13().isBlank()) {
      products
          .findEffectiveByEan13(request.ean13(), householdId)
          .ifPresent(
              existing -> {
                throw new CatalogApiException(
                    "EAN " + request.ean13() + " bestaat al in jouw catalogus",
                    CatalogApiException.Code.DUPLICATE_EAN,
                    409);
              });
    }
    Product product =
        Product.createHousehold(
            UUID.randomUUID(),
            householdId,
            blankToNull(request.ean13()),
            request.name(),
            request.category(),
            request.description(),
            toStorageRules(request.storageRules()),
            toForbiddenLocations(request.forbiddenLocations()),
            request.defaultLocation());
    // V2: allergeen-veld meenemen (normalisatie gebeurt in het domein).
    if (request.allergens() != null && !request.allergens().isEmpty()) {
      Product withAllergens =
          Product.restore(
              product.id(),
              product.ean13(),
              product.name(),
              product.category(),
              product.description(),
              product.scope(),
              product.ownerHouseholdId(),
              product.submittedByUserId(),
              product.submittedAt(),
              product.rejectionReason(),
              product.storageRules(),
              product.forbiddenLocations(),
              product.defaultLocation(),
              product.forkedFromProductId(),
              java.util.Set.copyOf(request.allergens()));
      product = withAllergens;
    }
    return toResponse(products.save(product));
  }

  /** POST /api/catalog/products/{id}/submit-for-review: HOUSEHOLD → PENDING (spec §4.3). */
  public ProductResponse submitForReview(UUID productId, UUID householdId, UUID userId) {
    Product product = requireOwnEffective(productId, householdId);
    if (product.scope() != Scope.HOUSEHOLD) {
      throw new CatalogApiException(
          "Alleen HOUSEHOLD-producten kunnen ingediend ter goedkeuring",
          CatalogApiException.Code.NOT_ALLOWED,
          422);
    }
    return toResponse(products.save(product.submitForReview(userId)));
  }

  /**
   * POST /api/catalog/products/{id}/fork: GLOBAL → eigen HOUSEHOLD-entry zonder EAN. 409 als het
   * huishouden de fork al heeft (gebruikersbeslissing slice 3d).
   */
  public ProductResponse fork(UUID globalProductId, UUID householdId) {
    Product global =
        products
            .findById(globalProductId)
            .orElseThrow(
                () ->
                    new CatalogApiException(
                        "Product niet gevonden", CatalogApiException.Code.NOT_FOUND, 404));
    if (global.scope() != Scope.GLOBAL) {
      throw new CatalogApiException(
          "Alleen GLOBAL producten kunnen geforkt worden",
          CatalogApiException.Code.NOT_ALLOWED,
          422);
    }
    boolean alreadyForked =
        products.findEffective(householdId, null, null, null, 0, 500).stream()
            .anyMatch(p -> Objects.equals(p.forkedFromProductId(), global.id()));
    if (alreadyForked) {
      throw new CatalogApiException(
          "Dit product is al geforkt in jouw huishouden",
          CatalogApiException.Code.ALREADY_FORKEDED,
          409);
    }
    Product fork = Product.fork(UUID.randomUUID(), global, householdId);
    return toResponse(products.save(fork));
  }

  // --- Helpers ---

  private Product requireOwnEffective(UUID productId, UUID householdId) {
    Product product =
        products
            .findById(productId)
            .orElseThrow(
                () ->
                    new CatalogApiException(
                        "Product niet gevonden", CatalogApiException.Code.NOT_FOUND, 404));
    if (!product.isEffectiveFor(householdId)) {
      throw new CatalogApiException(
          "Geen toegang tot dit product", CatalogApiException.Code.FORBIDDEN, 403);
    }
    return product;
  }

  private static void validateCreateRequest(CreateHouseholdProductRequest request) {
    if (request.name() == null || request.name().isBlank()) {
      throw new IllegalArgumentException("name is verplicht");
    }
    if (request.defaultLocation() == null) {
      throw new IllegalArgumentException("defaultLocation is verplicht");
    }
  }

  private static List<StorageRule> toStorageRules(List<StorageRuleDto> rules) {
    if (rules == null) {
      return List.of();
    }
    return rules.stream().map(r -> new StorageRule(r.location(), r.shelfLifeDays())).toList();
  }

  private static Set<StorageLocation> toForbiddenLocations(List<StorageLocation> locations) {
    if (locations == null) {
      return Set.of();
    }
    return Set.copyOf(locations);
  }

  private static String blankToNull(String value) {
    return value == null || value.isBlank() ? null : value;
  }

  static ProductResponse toResponse(Product product) {
    List<StorageRuleDto> rules =
        product.storageRules().stream()
            .map(r -> new StorageRuleDto(r.location(), r.shelfLifeDays()))
            .toList();
    List<StorageLocation> forbidden = List.copyOf(product.forbiddenLocations());
    return new ProductResponse(
        product.id(),
        product.ean13(),
        product.name(),
        product.category(),
        product.description(),
        product.scope(),
        product.ownerHouseholdId(),
        product.defaultLocation(),
        rules,
        forbidden,
        product.submittedByUserId(),
        product.submittedAt(),
        product.rejectionReason(),
        product.forkedFromProductId(),
        List.copyOf(product.allergens()));
  }
}
