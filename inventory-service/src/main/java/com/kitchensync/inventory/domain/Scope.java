package com.kitchensync.inventory.domain;

/**
 * Zichtbaarheid van een catalogus-entry (spec §3.3): {@code GLOBAL | PENDING | HOUSEHOLD}. De
 * "effectieve catalogus" van een huishouden = GLOBAL + eigen HOUSEHOLD + eigen PENDING.
 */
public enum Scope {
  GLOBAL,
  PENDING,
  HOUSEHOLD
}
