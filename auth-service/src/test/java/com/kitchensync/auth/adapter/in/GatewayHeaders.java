package com.kitchensync.auth.adapter.in;

import java.util.UUID;
import org.springframework.test.web.servlet.client.RestTestClient;

/**
 * Test-helper voor de JWT-trust-retrofit (fase 5-slice 0): auth-service decodeert geen RS256 meer —
 * authenticatie komt uit {@code X-User-Id}/{@code X-Household-Id}/{@code X-Role} + {@code
 * X-Gateway-Secret} (test-secret uit {@code auth.gateway.secret} in de test-yml). Zelfde patroon
 * als inventory/recipe {@code GatewayHeaders}.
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
