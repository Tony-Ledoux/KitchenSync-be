package com.kitchensync.recipe.domain;

/**
 * Zichtbaarheid van een catalogus-entry (spec §3.4): {@code GLOBAL | PENDING | HOUSEHOLD}. De
 * "effectieve catalogus" van een huishouden = GLOBAL + eigen HOUSEHOLD + eigen PENDING — idem
 * inventory (§3.3).
 */
public enum Scope {
  GLOBAL,
  PENDING,
  HOUSEHOLD
}
