package com.kitchensync.inventory.domain;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Port voor product-persistentie (spec §3.3). Filtert altijd op de effectieve catalogus: GLOBAL +
 * eigen HOUSEHOLD + eigen PENDING (tenant-isolatie, ArchUnit-regel 4).
 */
public interface ProductRepository {

  Product save(Product product);

  /**
   * Zoekt op EAN-13 binnen de effectieve catalogus van dit huishouden. Forks (ean13=null) worden
   * nooit gereturneerd: de EAN hoort bij de GLOBAL-bron (gebruikersbeslissing 3d).
   */
  Optional<Product> findEffectiveByEan13(String ean13, UUID householdId);

  /** GLOBAL-entry op EAN-13 (admin catalogus-expansie: uniciteits-check, spec §4.2). */
  Optional<Product> findGlobalByEan13(String ean13);

  /**
   * Effectieve catalogus-query (spec §3.3): GLOBAL + eigen HOUSEHOLD + eigen PENDING. Optionele
   * filters: zoekterm (name/ean13), category, scope.
   */
  List<Product> findEffective(
      UUID householdId, String search, String category, Scope scope, int page, int size);

  long countEffective(UUID householdId, String search, String category, Scope scope);

  Optional<Product> findById(UUID id);

  /** Alle PENDING producten (admin submit-queue, spec §4.2). */
  List<Product> findPending();
}
