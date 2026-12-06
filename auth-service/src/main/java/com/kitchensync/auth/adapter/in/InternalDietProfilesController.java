package com.kitchensync.auth.adapter.in;

import com.kitchensync.auth.application.DietProfilesUseCases;
import com.kitchensync.auth.application.DietProfilesUseCases.DietProfile;
import java.util.List;
import java.util.UUID;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Interne API (spec §4.7 + V16, docs/open-questions-fase4-5.md): {@code GET
 * /internal/households/{id}/diet-profiles} — alle leden + dependents met
 * allergieën/preferenties/dislikes, voor de menu-engine (fase 5, §5.2).
 *
 * <p>Geen JWT hier: de guard is {@link InternalSecretFilter} (X-Internal-Secret). householdId is
 * een pad-param (service-to-service, geen user-context) — de use-case filtert op het huishouden
 * (tenant-isolatie).
 */
@RestController
@RequestMapping("/internal/households")
public class InternalDietProfilesController {

  private final DietProfilesUseCases useCases;

  public InternalDietProfilesController(DietProfilesUseCases useCases) {
    this.useCases = useCases;
  }

  @GetMapping("/{id}/diet-profiles")
  public List<DietProfile> dietProfiles(@PathVariable UUID id) {
    return useCases.dietProfilesForHousehold(id);
  }
}
