package com.kitchensync.auth.adapter.in;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;

/**
 * JWT-trust-retrofit (fase 5-slice 0): de header→authentication-mapping van GatewayClaimsFilter —
 * userId-UUID + ROLE_-authorities; ongeldige/ontbrekende headers → null (de security-chain beslist
 * dan, geen crash).
 */
class GatewayClaimsFilterTest {

  @Test
  void validHeadersProduceAuthentication() {
    UUID userId = UUID.randomUUID();
    UUID householdId = UUID.randomUUID();

    UsernamePasswordAuthenticationToken auth =
        GatewayClaimsFilter.fromHeaders(userId.toString(), "ADMIN", householdId.toString());

    assertThat(auth).isNotNull();
    assertThat(auth.getPrincipal()).isEqualTo(userId);
    assertThat(auth.getAuthorities()).anyMatch(a -> a.getAuthority().equals("ROLE_ADMIN"));
    assertThat(((GatewayClaimsFilter.GatewayDetails) auth.getDetails()).householdId())
        .isEqualTo(householdId.toString());
  }

  @Test
  void missingUserIdIsNoAuthentication() {
    assertThat(GatewayClaimsFilter.fromHeaders(null, "USER", null)).isNull();
    assertThat(GatewayClaimsFilter.fromHeaders("", "USER", null)).isNull();
    assertThat(GatewayClaimsFilter.fromHeaders("geen-uuid", "USER", null)).isNull();
  }

  @Test
  void missingRoleYieldsNoAuthorities() {
    UsernamePasswordAuthenticationToken auth =
        GatewayClaimsFilter.fromHeaders(UUID.randomUUID().toString(), null, null);

    assertThat(auth).isNotNull();
    assertThat(auth.getAuthorities()).isEmpty();
  }
}
