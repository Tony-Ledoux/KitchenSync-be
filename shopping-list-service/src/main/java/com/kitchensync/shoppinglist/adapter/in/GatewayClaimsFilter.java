package com.kitchensync.shoppinglist.adapter.in;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.Collection;
import java.util.List;
import java.util.UUID;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.authentication.WebAuthenticationDetailsSource;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * JWT-trust-retrofit (fase 5-slice 0, gebruikersbeslissing dec 2026 — spec §10 "JWT-trust"): de
 * gateway valideert het RS256-JWT één keer en stuurt de claims door als headers ({@code X-User-Id},
 * {@code X-Household-Id}, {@code X-Role}) plus {@code X-Gateway-Secret}. Shopping-list trust die
 * headers + secret-guard i.p.v. zelf te decoderen (geen RS256-decode meer in deze service).
 *
 * <p>Fail-closed: secret-ontbreekt/verkeerd → geen authenticatie uit headers (de security-chain
 * beslist dan: 401/403). Deze filter draait INSIDE de security-chain ({@code
 * addFilterBefore(AnonymousAuthenticationFilter)} in {@code SecurityConfig}), niet als losse
 * FilterRegistrationBean — Security 7's {@code SecurityContextHolderFilter} overschrijft anders een
 * buiten-de-chain gezette context (403 ondanks geldige headers).
 */
public class GatewayClaimsFilter extends OncePerRequestFilter {

  public static final String USER_ID_HEADER = "X-User-Id";
  public static final String HOUSEHOLD_ID_HEADER = "X-Household-Id";
  public static final String ROLE_HEADER = "X-Role";
  public static final String GATEWAY_SECRET_HEADER = "X-Gateway-Secret";

  private final String expectedSecret;

  public GatewayClaimsFilter(String expectedSecret) {
    this.expectedSecret = expectedSecret;
  }

  @Override
  protected void doFilterInternal(
      HttpServletRequest request, HttpServletResponse response, FilterChain filterChain)
      throws ServletException, IOException {
    String secret = request.getHeader(GATEWAY_SECRET_HEADER);
    if (expectedSecret == null || expectedSecret.isBlank() || !expectedSecret.equals(secret)) {
      // Fail-closed: geen geldige gateway-secret → geen authenticatie uit headers.
      filterChain.doFilter(request, response);
      return;
    }
    String userId = request.getHeader(USER_ID_HEADER);
    if (userId != null
        && !userId.isBlank()
        && SecurityContextHolder.getContext().getAuthentication() == null) {
      UsernamePasswordAuthenticationToken authentication =
          fromHeaders(
              userId, request.getHeader(ROLE_HEADER), request.getHeader(HOUSEHOLD_ID_HEADER));
      if (authentication != null) {
        authentication.setDetails(new WebAuthenticationDetailsSource().buildDetails(request));
        SecurityContextHolder.getContext().setAuthentication(authentication);
      }
    }
    filterChain.doFilter(request, response);
  }

  /**
   * Bouwt een authentication uit gateway-headers: userId-UUID + ROLE_-authorities. Ongeldige/
   * ontbrekende userId → null (geen authenticatie; de security-chain beslist dan).
   */
  static UsernamePasswordAuthenticationToken fromHeaders(
      String userId, String role, String householdId) {
    if (userId == null || userId.isBlank()) {
      return null;
    }
    UUID id;
    try {
      id = UUID.fromString(userId);
    } catch (IllegalArgumentException e) {
      return null;
    }
    Collection<GrantedAuthority> authorities =
        role == null || role.isBlank()
            ? List.of()
            : List.of(new SimpleGrantedAuthority("ROLE_" + role));
    UsernamePasswordAuthenticationToken authentication =
        new UsernamePasswordAuthenticationToken(id, null, authorities);
    authentication.setDetails(new GatewayDetails(householdId));
    return authentication;
  }

  /** Details-drager: het gevalideerde household-id uit de gateway-header. */
  record GatewayDetails(String householdId) {}
}
