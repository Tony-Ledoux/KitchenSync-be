package com.kitchensync.inventory.application;

import com.kitchensync.inventory.application.CatalogDtos.CreateItemRequest;
import com.kitchensync.inventory.application.CatalogDtos.DiscardItemRequest;
import com.kitchensync.inventory.application.CatalogDtos.ItemResponse;
import com.kitchensync.inventory.application.CatalogDtos.UpdateItemRequest;
import com.kitchensync.inventory.domain.DiscardHistoryRepository;
import com.kitchensync.inventory.domain.DiscardedItem;
import com.kitchensync.inventory.domain.Item;
import com.kitchensync.inventory.domain.ItemRepository;
import com.kitchensync.inventory.domain.Product;
import com.kitchensync.inventory.domain.ProductRepository;
import com.kitchensync.inventory.domain.StorageLocation;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Service;

/**
 * Use-cases voor de items-API (spec §4.3 + gebruikersbeslissingen slice 3d/3e):
 *
 * <ul>
 *   <li>aanmaken: product-item (EAN/regels toepassen) of handmatig item; expiryDate optioneel —
 *       indien gegeven handmatige overschrijving (etiket-aflezing), anders herberekenen
 *   <li>patchen: quantity, location (→ verval herberekenen; forbidden → 422), expiryDate (handmatig
 *       overschrijven; indien niet gegeven → berekend)
 *   <li>discard: IN_USE → DISCARDED + DiscardedItem-historiek-record (UBL §2)
 * </ul>
 */
@Service
public class ItemUseCases {

  private final ItemRepository items;
  private final ProductRepository products;
  private final DiscardHistoryRepository discardHistory;

  public ItemUseCases(
      ItemRepository items, ProductRepository products, DiscardHistoryRepository discardHistory) {
    this.items = items;
    this.products = products;
    this.discardHistory = discardHistory;
  }

  // --- Queries ---

  public List<ItemResponse> list(
      UUID householdId, StorageLocation location, Integer expiringWithinDays) {
    return items.findInUse(householdId, location, expiringWithinDays).stream()
        .map(ItemUseCases::toResponse)
        .toList();
  }

  // --- Mutaties ---

  /** POST /api/items: product-item of handmatig item (spec §3.3: productId optioneel). */
  public ItemResponse create(UUID householdId, CreateItemRequest request) {
    validateCreate(request);
    LocalDate today = LocalDate.now();
    Item item;
    if (request.productId() != null) {
      Product product =
          products
              .findById(request.productId())
              .orElseThrow(
                  () ->
                      new CatalogApiException(
                          "Product niet gevonden", CatalogApiException.Code.NOT_FOUND, 404));
      if (!product.isEffectiveFor(householdId)) {
        throw new CatalogApiException(
            "Geen toegang tot dit product", CatalogApiException.Code.FORBIDDEN, 403);
      }
      item =
          Item.create(
              UUID.randomUUID(),
              householdId,
              product,
              request.quantity(),
              request.unit(),
              request.location(),
              today);
    } else {
      item =
          Item.createManual(
              UUID.randomUUID(),
              householdId,
              request.name(),
              request.quantity(),
              request.unit(),
              request.location(),
              today);
    }
    // Gebruikersbeslissing slice 3e: expiryDate indien gegeven = handmatige overschrijving
    // (etiket-aflezing); anders blijft de berekende expiry uit de bewaarregel staan.
    if (request.expiryDate() != null) {
      item = item.withExpiryDate(request.expiryDate());
    }
    return toResponse(items.save(item));
  }

  /**
   * PATCH /api/items/{id}: alleen opgegeven velden wijzigen. Volgorde: locatie eerst (→ verval
   * herberekenen), daarna expiryDate (handmatige overschrijving wint), quantity onafhankelijk.
   * Forbidden location → ForbiddenLocationException → 422 (advice).
   */
  public ItemResponse update(UUID itemId, UUID householdId, UpdateItemRequest request) {
    Item item = requireItem(itemId, householdId);
    LocalDate today = LocalDate.now();

    Item updated = item;
    if (request.location() != null && request.location() != item.location()) {
      Product product = resolveProduct(item);
      updated = updated.relocateTo(request.location(), today, product);
    }
    if (request.expiryDate() != null) {
      updated = updated.withExpiryDate(request.expiryDate());
    }
    if (request.quantity() != null) {
      updated = updated.withQuantity(request.quantity());
    }
    return toResponse(items.save(updated));
  }

  /** POST /api/items/{id}/discard: IN_USE → DISCARDED + historiek-record (spec §4.3). */
  public ItemResponse discard(UUID itemId, UUID householdId, DiscardItemRequest request) {
    if (request == null || request.reason() == null) {
      throw new IllegalArgumentException("reason is verplicht");
    }
    Item item = requireItem(itemId, householdId);
    Item discarded = item.discard();
    items.save(discarded);
    discardHistory.save(
        new DiscardedItem(
            UUID.randomUUID(),
            householdId,
            item.productId(),
            item.name(),
            item.quantity(),
            item.unit(),
            request.reason(),
            Instant.now()));
    return toResponse(discarded);
  }

  // --- Helpers ---

  private Item requireItem(UUID itemId, UUID householdId) {
    return items
        .findByIdAndHouseholdId(itemId, householdId)
        .orElseThrow(
            () ->
                new CatalogApiException(
                    "Item niet gevonden", CatalogApiException.Code.NOT_FOUND, 404));
  }

  private Product resolveProduct(Item item) {
    if (item.productId() == null) {
      return null;
    }
    return products.findById(item.productId()).orElse(null);
  }

  private static void validateCreate(CreateItemRequest request) {
    if (request.quantity() == null || request.quantity().signum() <= 0) {
      throw new IllegalArgumentException("quantity is verplicht en moet > 0 zijn");
    }
    if (request.location() == null) {
      throw new IllegalArgumentException("location is verplicht");
    }
    if (request.productId() == null && (request.name() == null || request.name().isBlank())) {
      throw new IllegalArgumentException("name is verplicht voor een handmatig item");
    }
    if (request.unit() == null || request.unit().isBlank()) {
      throw new IllegalArgumentException("unit is verplicht");
    }
  }

  static ItemResponse toResponse(Item item) {
    return new CatalogDtos.ItemResponse(
        item.id(),
        item.householdId(),
        item.productId(),
        item.name(),
        item.quantity(),
        item.unit(),
        item.location(),
        item.expiryDate(),
        item.addedAt(),
        item.status().name());
  }
}
