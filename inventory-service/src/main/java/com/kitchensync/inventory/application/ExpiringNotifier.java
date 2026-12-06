package com.kitchensync.inventory.application;

import java.util.UUID;

/**
 * Port voor de expiring-notificatie (spec fase 3 / §4.7): de scheduler meldt items die binnen het
 * venster verlopen; de implementatie stuurt (fase 5: notification-service-digest, nu een log-stub).
 * Bewust een port: de scheduler kent geen transport.
 */
public interface ExpiringNotifier {

  /**
   * @param householdId huishouden met expiring items
   * @param itemName naam van het item ( Voor de digest-melding)
   * @param expiryDate datum waarop het item verloopt
   */
  void notifyExpiring(UUID householdId, String itemName, java.time.LocalDate expiryDate);
}
