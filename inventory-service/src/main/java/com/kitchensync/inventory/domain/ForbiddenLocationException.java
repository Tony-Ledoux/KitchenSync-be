package com.kitchensync.inventory.domain;

/**
 * Gooit een item in de verboden opslaglocatie (spec §3.3: forbiddenLocations → 422, bv. eieren
 * nooit in de vriezer). De adapter mapt dit naar een RFC-7807-422-probleem.
 */
public class ForbiddenLocationException extends RuntimeException {

  public ForbiddenLocationException(String message) {
    super(message);
  }
}
