package com.kitchensync.inventory.domain;

/** Reden waarom een item is weggegooid (spec §3.3: EXPIRED | SPOILED | OTHER). */
public enum DiscardReason {
  EXPIRED,
  SPOILED,
  OTHER
}
