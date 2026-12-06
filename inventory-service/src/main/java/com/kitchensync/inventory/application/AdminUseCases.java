package com.kitchensync.inventory.application;

import com.kitchensync.inventory.application.CatalogDtos.CreateHouseholdProductRequest;
import com.kitchensync.inventory.application.CatalogDtos.ProductResponse;
import com.kitchensync.inventory.domain.Product;
import com.kitchensync.inventory.domain.ProductRepository;
import com.kitchensync.inventory.domain.Scope;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Service;

/**
 * Use-cases voor de admin-catalogus (spec §4.2): submit-queue (PENDING producten), approve (PENDING
 * → GLOBAL, audit blijft) en reject (PENDING → HOUSEHOLD + reden). De notification op
 * approve/reject (notify ADMIN/submitter) komt in fase 5 via notification-service — nu alleen de
 * domeinovergang + audit-velden.
 *
 * <p>NB: PUT /admin/products/{id} (GLOBAL product wijzigen) is bewust opgeschoven — het domein is
 * immutable zonder update-semantiek; zien in de handoff-ontwerpschuld.
 */
@Service
public class AdminUseCases {

  private final ProductRepository products;

  public AdminUseCases(ProductRepository products) {
    this.products = products;
  }

  /** GET /admin/submissions?type=PRODUCT&status=PENDING — submit-queue (products). */
  public List<ProductResponse> listSubmissions(String type, String status) {
    if (type != null && !type.isBlank() && !"PRODUCT".equalsIgnoreCase(type)) {
      throw new IllegalArgumentException("Alleen type=PRODUCT wordt door inventory bediend");
    }
    if (status != null && !status.isBlank() && !"PENDING".equalsIgnoreCase(status)) {
      throw new IllegalArgumentException("Alleen status=PENDING wordt ondersteund");
    }
    return products.findPending().stream().map(CatalogUseCases::toResponse).toList();
  }

  /** POST /admin/submissions/products/{id}/approve — PENDING → GLOBAL (spec §4.2). */
  public ProductResponse approve(UUID productId) {
    Product product = requirePending(productId);
    return CatalogUseCases.toResponse(products.save(product.approve()));
  }

  /** POST /admin/submissions/products/{id}/reject — PENDING → HOUSEHOLD + reden. */
  public ProductResponse reject(UUID productId, String reason) {
    if (reason == null || reason.isBlank()) {
      throw new IllegalArgumentException("reason is verplicht bij reject");
    }
    Product product = requirePending(productId);
    return CatalogUseCases.toResponse(products.save(product.reject(reason.trim())));
  }

  /**
   * POST /admin/products — direct GLOBAL product aanmaken (catalogus-expansie). Dubbele GLOBAL-EAN
   * → 409 (zelfde code als de huishouden-flow).
   */
  public ProductResponse createGlobal(CreateHouseholdProductRequest request) {
    if (request.name() == null || request.name().isBlank()) {
      throw new IllegalArgumentException("name is verplicht");
    }
    if (request.defaultLocation() == null) {
      throw new IllegalArgumentException("defaultLocation is verplicht");
    }
    if (request.ean13() != null && !request.ean13().isBlank()) {
      // Uniciteits-scope voor catalogus-expansie: GLOBAL-entries (spec §4.2).
      products
          .findGlobalByEan13(request.ean13())
          .ifPresent(
              existing -> {
                throw new CatalogApiException(
                    "EAN " + request.ean13() + " bestaat al in de globale catalogus",
                    CatalogApiException.Code.DUPLICATE_EAN,
                    409);
              });
    }
    Product product =
        Product.createGlobal(
            UUID.randomUUID(),
            blankToNull(request.ean13()),
            request.name(),
            request.category(),
            request.description(),
            request.storageRules() == null
                ? List.of()
                : request.storageRules().stream()
                    .map(
                        r ->
                            new com.kitchensync.inventory.domain.StorageRule(
                                r.location(), r.shelfLifeDays()))
                    .toList(),
            request.forbiddenLocations() == null
                ? java.util.Set.of()
                : java.util.Set.copyOf(request.forbiddenLocations()),
            request.defaultLocation());
    return CatalogUseCases.toResponse(products.save(product));
  }

  private Product requirePending(UUID productId) {
    Product product =
        products
            .findById(productId)
            .orElseThrow(
                () ->
                    new CatalogApiException(
                        "Product niet gevonden", CatalogApiException.Code.NOT_FOUND, 404));
    if (product.scope() != Scope.PENDING) {
      throw new CatalogApiException(
          "Alleen PENDING-producten staan in de submit-queue",
          CatalogApiException.Code.NOT_ALLOWED,
          422);
    }
    return product;
  }

  private static String blankToNull(String value) {
    return value == null || value.isBlank() ? null : value;
  }
}
