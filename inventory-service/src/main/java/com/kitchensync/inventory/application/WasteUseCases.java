package com.kitchensync.inventory.application;

import com.kitchensync.inventory.application.CatalogDtos.DiscardedItemResponse;
import com.kitchensync.inventory.application.CatalogDtos.WasteSummary;
import com.kitchensync.inventory.domain.DiscardHistoryRepository;
import com.kitchensync.inventory.domain.DiscardedItem;
import com.kitchensync.inventory.domain.Product;
import com.kitchensync.inventory.domain.ProductRepository;
import java.time.Instant;
import java.time.YearMonth;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.stereotype.Service;

/**
 * Use-cases voor de afvalhistoriek (spec §4.3 + gebruikersbeslissing slice 3f): GET-list en GET
 * /api/waste/summary met stats totaal / per maand (YYYY-MM) / per <b>productcategorie</b>
 * (categorie van het product; handmatige items zonder product → "Overig"). De summary is een
 * aggregaat over de historiek en wordt nooit gecast (§5.4: "nooit gecast" geldt voor
 * real-time/data-intiteit; dit endpoint leest vers uit Mongo).
 */
@Service
public class WasteUseCases {

  static final String OVERIG = "Overig";

  private static final DateTimeFormatter MONTH = DateTimeFormatter.ofPattern("yyyy-MM");

  private final DiscardHistoryRepository discardHistory;
  private final ProductRepository products;

  public WasteUseCases(DiscardHistoryRepository discardHistory, ProductRepository products) {
    this.discardHistory = discardHistory;
    this.products = products;
  }

  /** GET /api/waste: historiek van één huishouden, optioneel venster [from, to]. */
  public List<DiscardedItemResponse> list(UUID householdId, Instant from, Instant to) {
    return discardHistory.findByHouseholdId(householdId, from, to).stream()
        .map(
            r ->
                new DiscardedItemResponse(
                    r.id(),
                    r.householdId(),
                    r.productId(),
                    r.name(),
                    r.quantity(),
                    r.unit(),
                    r.reason(),
                    r.discardedAt()))
        .toList();
  }

  /** GET /api/waste/summary: totaal + per maand + per productcategorie. */
  public WasteSummary summary(UUID householdId) {
    List<DiscardedItem> records = discardHistory.findByHouseholdId(householdId, null, null);

    Map<String, Long> perMonth = new LinkedHashMap<>();
    Map<String, Long> perCategory = new LinkedHashMap<>();
    for (DiscardedItem record : records) {
      String month = YearMonth.from(record.discardedAt().atZone(ZoneOffset.UTC)).format(MONTH);
      perMonth.merge(month, 1L, Long::sum);
      perCategory.merge(categoryOf(record), 1L, Long::sum);
    }
    return new WasteSummary(records.size(), perMonth, perCategory);
  }

  /** Categorie van het product; handmatige items (zonder product) → "Overig". */
  private String categoryOf(DiscardedItem record) {
    if (record.productId() == null) {
      return OVERIG;
    }
    Product product = products.findById(record.productId()).orElse(null);
    return product == null || product.category() == null || product.category().isBlank()
        ? OVERIG
        : product.category();
  }
}
