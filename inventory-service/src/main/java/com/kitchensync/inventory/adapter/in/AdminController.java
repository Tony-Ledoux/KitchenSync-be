package com.kitchensync.inventory.adapter.in;

import com.kitchensync.inventory.application.AdminUseCases;
import com.kitchensync.inventory.application.CatalogDtos.CreateHouseholdProductRequest;
import com.kitchensync.inventory.application.CatalogDtos.ProductResponse;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * Admin-catalogus (spec §4.2): submit-queue + approve/reject + directe GLOBAL-aanmaak.
 * SecurityConfig dwingt ROLE_ADMIN af op /admin/** (403 anders). De notification-flows (notify
 * ADMIN bij submit, submitter bij afkeuring) komen in fase 5.
 *
 * <p>NB: PUT /admin/products/{id} (GLOBAL wijzigen) is opgeschoven — immutable domein zonder
 * update-semantiek; zien in de handoff-ontwerpschuld.
 */
@RestController
@RequestMapping("/admin")
public class AdminController {

  private final AdminUseCases useCases;

  public AdminController(AdminUseCases useCases) {
    this.useCases = useCases;
  }

  @GetMapping("/submissions")
  public List<ProductResponse> submissions(
      @RequestParam(required = false) String type, @RequestParam(required = false) String status) {
    return useCases.listSubmissions(type, status);
  }

  @PostMapping("/submissions/products/{id}/approve")
  public ProductResponse approve(@PathVariable UUID id) {
    return useCases.approve(id);
  }

  @PostMapping("/submissions/products/{id}/reject")
  public ProductResponse reject(@PathVariable UUID id, @RequestBody Map<String, String> body) {
    return useCases.reject(id, body == null ? null : body.get("reason"));
  }

  @PostMapping("/products")
  @ResponseStatus(HttpStatus.CREATED)
  public ProductResponse createGlobal(@RequestBody CreateHouseholdProductRequest request) {
    return useCases.createGlobal(request);
  }
}
