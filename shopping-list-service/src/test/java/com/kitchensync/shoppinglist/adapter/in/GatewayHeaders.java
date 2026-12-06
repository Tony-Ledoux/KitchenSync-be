package com.kitchensync.shoppinglist.adapter.in;

import java.util.UUID;
import org.springframework.test.web.servlet.client.RestTestClient;

/**
 * Test-helpers voor de JWT-trust-retrofit (fase 5-slice 0): gateway-headers zetten op een
 * RestTestClient-spec. shopping-list decodeert geen RS256 meer — authenticatie komt uit {@code
 * X-User-Id}/{@code X-Household-Id}/{@code X-Role} + {@code X-Gateway-Secret} (test-secret uit
 * {@code shopping-list.gateway.secret} in de test-yml).
 *
 * <p>Overloaden op het concrete type (RequestHeadersUriSpec / RequestBodyUriSpec) — generiek zou de
 * chain-caputure breken (gemeten, compile-fout in inventory CatalogApiTest).
 */
final class GatewayHeaders {

  static final String SECRET = "test-gateway-secret";

  private GatewayHeaders() {}

  static RestTestClient.RequestHeadersUriSpec<?> apply(
      RestTestClient.RequestHeadersUriSpec<?> spec, UUID userId, UUID householdId, String role) {
    return (RestTestClient.RequestHeadersUriSpec<?>)
        spec.header("X-User-Id", userId.toString())
            .header("X-Household-Id", householdId.toString())
            .header("X-Role", role)
            .header("X-Gateway-Secret", SECRET);
  }

  static RestTestClient.RequestBodyUriSpec apply(
      RestTestClient.RequestBodyUriSpec spec, UUID userId, UUID householdId, String role) {
    return (RestTestClient.RequestBodyUriSpec)
        spec.header("X-User-Id", userId.toString())
            .header("X-Household-Id", householdId.toString())
            .header("X-Role", role)
            .header("X-Gateway-Secret", SECRET);
  }
}
