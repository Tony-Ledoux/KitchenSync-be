package com.kitchensync.inventory.adapter.in;

import com.kitchensync.inventory.application.CatalogDtos.DiscardedItemResponse;
import com.kitchensync.inventory.application.CatalogDtos.WasteSummary;
import com.kitchensync.inventory.application.WasteUseCases;
import jakarta.servlet.http.HttpServletRequest;
import java.time.Instant;
import java.util.List;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Afvalhistoriek (spec §4.3): GET /api/waste (lijst, optioneel venster) en GET /api/waste/summary
 * (stats: totaal, per maand, per productcategorie — gebruikersbeslissing slice 3f). Nooit gecast
 * (§5.4). JWT-trust-retrofit (fase 5-slice 0): household-context uit de {@code X-Household-Id}-
 * header (gevalideerd door de gateway).
 */
@RestController
@RequestMapping("/api/waste")
public class WasteController {

  private final WasteUseCases useCases;

  public WasteController(WasteUseCases useCases) {
    this.useCases = useCases;
  }

  @GetMapping
  public List<DiscardedItemResponse> list(
      @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME)
          Instant from,
      @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME)
          Instant to,
      HttpServletRequest request) {
    return useCases.list(CatalogController.householdId(request), from, to);
  }

  @GetMapping("/summary")
  public WasteSummary summary(HttpServletRequest request) {
    return useCases.summary(CatalogController.householdId(request));
  }
}
