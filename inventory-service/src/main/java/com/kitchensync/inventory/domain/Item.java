package com.kitchensync.inventory.domain;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

/**
 * Voorraad-item van één huishouden (spec §3.3): product of handmatige naam, kwantiteit,
 * opslaglocatie, expiryDate en status. Immutable — location-wijziging geeft een nieuw object met
 * herberekende expiry (spec §3.3: vlees koelkast 3 d ↔ vriezer 180 d).
 */
public final class Item {

  private final UUID id;
  private final UUID householdId;
  private final UUID productId;
  private final String name;
  private final BigDecimal quantity;
  private final String unit;
  private final StorageLocation location;
  private final LocalDate expiryDate;
  private final Instant addedAt;
  private final ItemStatus status;

  private Item(
      UUID id,
      UUID householdId,
      UUID productId,
      String name,
      BigDecimal quantity,
      String unit,
      StorageLocation location,
      LocalDate expiryDate,
      Instant addedAt,
      ItemStatus status) {
    this.id = id;
    this.householdId = householdId;
    this.productId = productId;
    this.name = name;
    this.quantity = quantity;
    this.unit = unit;
    this.location = location;
    this.expiryDate = expiryDate;
    this.addedAt = addedAt;
    this.status = status;
  }

  /** Item toevoegen met product: expiry = addedOn + shelfLifeDays van de productregel. */
  public static Item create(
      UUID id,
      UUID householdId,
      Product product,
      BigDecimal quantity,
      String unit,
      StorageLocation location,
      LocalDate addedOn) {
    if (product == null) {
      throw new IllegalArgumentException("product is verplicht voor Item.create");
    }
    requireAllowed(product, location);
    LocalDate expiry = null;
    var shelfLife = product.shelfLifeDaysFor(location);
    if (shelfLife.isPresent()) {
      expiry = addedOn.plusDays(shelfLife.getAsInt());
    }
    return new Item(
        id,
        householdId,
        product.id(),
        product.name(),
        quantity,
        unit,
        location,
        expiry,
        addedOn.atStartOfDay(java.time.ZoneOffset.UTC).toInstant(),
        ItemStatus.IN_USE);
  }

  /** Handmatig item zonder catalogus-entry (spec §3.3: productId optioneel) — geen expiry. */
  public static Item createManual(
      UUID id,
      UUID householdId,
      String name,
      BigDecimal quantity,
      String unit,
      StorageLocation location,
      LocalDate addedOn) {
    return new Item(
        id,
        householdId,
        null,
        name,
        quantity,
        unit,
        location,
        null,
        addedOn.atStartOfDay(java.time.ZoneOffset.UTC).toInstant(),
        ItemStatus.IN_USE);
  }

  /** Herconstitueert een bestaand item (uit persistentie). */
  public static Item restore(
      UUID id,
      UUID householdId,
      UUID productId,
      String name,
      BigDecimal quantity,
      String unit,
      StorageLocation location,
      LocalDate expiryDate,
      Instant addedAt,
      ItemStatus status) {
    return new Item(
        id, householdId, productId, name, quantity, unit, location, expiryDate, addedAt, status);
  }

  /**
   * Locatie wijzigen: expiry herberekenen met de nieuwe regel (spec §3.3). Het product (of null
   * voor handmatige items) bepaalt de regels; forbidden locations → 422.
   */
  public Item relocateTo(StorageLocation newLocation, LocalDate today, Product product) {
    if (product != null) {
      requireAllowed(product, newLocation);
      LocalDate expiry = null;
      var shelfLife = product.shelfLifeDaysFor(newLocation);
      if (shelfLife.isPresent()) {
        expiry = today.plusDays(shelfLife.getAsInt());
      }
      return new Item(
          id, householdId, productId, name, quantity, unit, newLocation, expiry, addedAt, status);
    }
    return new Item(
        id, householdId, productId, name, quantity, unit, newLocation, null, addedAt, status);
  }

  /** Weggooien: IN_USE → DISCARDED. De use-case schrijft een DiscardedItem-historiek-record. */
  public Item discard() {
    if (status != ItemStatus.IN_USE) {
      throw new IllegalStateException("Alleen IN_USE-items kunnen weggegooid worden");
    }
    return new Item(
        id,
        householdId,
        productId,
        name,
        quantity,
        unit,
        location,
        expiryDate,
        addedAt,
        ItemStatus.DISCARDED);
  }

  /** Kwantiteit aanpassen (geen expiry-herberekening: quantity verandert de houdbaarheid niet). */
  public Item withQuantity(BigDecimal newQuantity) {
    if (newQuantity == null || newQuantity.signum() <= 0) {
      throw new IllegalArgumentException("quantity moet > 0 zijn");
    }
    return new Item(
        id, householdId, productId, name, newQuantity, unit, location, expiryDate, addedAt, status);
  }

  /**
   * Handmatige expiry-overschrijving (gebruikersbeslissing slice 3e: de gebruiker leest de datum
   * vaak van het etiket; ontbreekt de datum → herberekenen via relocateTo/create).
   */
  public Item withExpiryDate(LocalDate newExpiryDate) {
    if (newExpiryDate == null) {
      throw new IllegalArgumentException("expiryDate mag niet null zijn bij withExpiryDate");
    }
    return new Item(
        id, householdId, productId, name, quantity, unit, location, newExpiryDate, addedAt, status);
  }

  /** Verloopt dit item binnen {@code days} dagen vanaf {@code today}? (scheduler + filter) */
  public boolean isExpiringWithin(int days, LocalDate today) {
    if (expiryDate == null) {
      return false;
    }
    return !expiryDate.isAfter(today.plusDays(days));
  }

  private static void requireAllowed(Product product, StorageLocation location) {
    if (!product.canBeStoredAt(location)) {
      throw new ForbiddenLocationException(
          "Product '"
              + product.name()
              + "' mag niet bewaard worden op "
              + location
              + " (forbidden location)");
    }
  }

  public UUID id() {
    return id;
  }

  public UUID householdId() {
    return householdId;
  }

  public UUID productId() {
    return productId;
  }

  public String name() {
    return name;
  }

  public BigDecimal quantity() {
    return quantity;
  }

  public String unit() {
    return unit;
  }

  public StorageLocation location() {
    return location;
  }

  public LocalDate expiryDate() {
    return expiryDate;
  }

  public Instant addedAt() {
    return addedAt;
  }

  public ItemStatus status() {
    return status;
  }
}
