package com.kitchensync.auth.adapter.in;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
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
 * {@code X-Household-Id}, {@code X-Role}) plus {@code X-Gateway-Secret}. Services trusten die
 * headers + secret-guard i.p.v. zelf te decoderen.
 *
 * <p>Auth-service is de token-issuer: het decodeert tokens zelf (RS256, {@link SecurityConfig}) EN
 * accepteert gateway-headers zodra de {@code X-Gateway-Secret} klopt (auth kan ook achter de
 * gateway draaien). Zonder secret-header of met een verkeerde secret blijft de RS256-decode leidend
 * (fail-closed, geen spoofing-pad).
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
    if (expectedSecret != null
        && !expectedSecret.isBlank()
        && expectedSecret.equals(secret)
        && SecurityContextHolder.getContext().getAuthentication() == null) {
      String userId = request.getHeader(USER_ID_HEADER);
      if (userId != null && !userId.isBlank()) {
        UsernamePasswordAuthenticationToken authentication =
            fromHeaders(
                userId, request.getHeader(ROLE_HEADER), request.getHeader(HOUSEHOLD_ID_HEADER));
        if (authentication != null) {
          authentication.setDetails(new WebAuthenticationDetailsSource().buildDetails(request));
          SecurityContextHolder.getContext().setAuthentication(authentication);
        }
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
    List<GrantedAuthority> authorities =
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
