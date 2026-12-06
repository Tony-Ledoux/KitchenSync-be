package com.kitchensync.shoppinglist.application;

import java.util.UUID;

/**
 * SSE-event-types (spec §4.6, default V14): item toegevoegd/bijgewerkt/verwijderd + lijst compleet
 * (alle items afgevinkt → status COMPLETED + event). De stream zelf is een {@code
 * SseEmitter}-registry per lijst (adapter.in; servlet-MVC).
 */
public record ListEvent(String type, UUID listId, Object payload) {

  public static final String ITEM_ADDED = "LIST_ITEM_ADDED";
  public static final String ITEM_UPDATED = "LIST_ITEM_UPDATED";
  public static final String ITEM_REMOVED = "LIST_ITEM_REMOVED";
  public static final String LIST_COMPLETED = "LIST_COMPLETED";

  public static ListEvent itemAdded(UUID listId, Object payload) {
    return new ListEvent(ITEM_ADDED, listId, payload);
  }

  public static ListEvent itemUpdated(UUID listId, Object payload) {
    return new ListEvent(ITEM_UPDATED, listId, payload);
  }

  public static ListEvent itemRemoved(UUID listId, Object payload) {
    return new ListEvent(ITEM_REMOVED, listId, payload);
  }

  public static ListEvent listCompleted(UUID listId) {
    return new ListEvent(LIST_COMPLETED, listId, null);
  }
}
