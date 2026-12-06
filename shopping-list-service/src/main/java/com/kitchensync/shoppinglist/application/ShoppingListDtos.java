package com.kitchensync.shoppinglist.application;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** DTO's van de shopping-list-API (fase 5, spec §4.6). Records; immutable. */
public final class ShoppingListDtos {

  private ShoppingListDtos() {}

  /** Lijst-weergave (GET /api/shopping-lists/{id} + mutatie-antwoorden). */
  public record ShoppingListResponse(
      UUID id,
      UUID householdId,
      java.time.LocalDate weekStart,
      com.kitchensync.shoppinglist.domain.ShoppingList.Status status,
      UUID generatedFromMenuId,
      Instant createdAt,
      List<ListItemResponse> items) {}

  /** Item-weergave (met source-flag, afvink-state). */
  public record ListItemResponse(
      UUID id,
      String name,
      java.math.BigDecimal quantity,
      String unit,
      com.kitchensync.shoppinglist.domain.ShoppingList.Source source,
      String productEan13,
      boolean checkedOff,
      UUID checkedBy,
      Instant checkedAt) {}

  /** Handmatig item toevoegen (POST /api/shopping-lists/{id}/items). */
  public record AddItemRequest(String name, java.math.BigDecimal quantity, String unit) {}

  /** Afvinken wijzigen (PATCH /api/shopping-lists/{id}/items/{itemId}). */
  public record UpdateItemRequest(Boolean checkedOff) {}
}
