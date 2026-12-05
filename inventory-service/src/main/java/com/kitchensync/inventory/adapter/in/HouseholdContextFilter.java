package com.kitchensync.inventory.adapter.in;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Huishouden-context op /api/** (spec §4.7: "gevalideerd tegen de token-claims van de user"): de
 * {@code X-Household-Id}-header moet één-op-één het {@code hh}-claim van het JWT matchen.
 *
 * <ul>
 *   <li>header ontbreekt/leeg → 400 {@code household-context-required}
 *   <li>header geen UUID → 400 {@code household-context-invalid}
 *   <li>header ≠ hh-claim (of token heeft geen hh-claim) → 403 {@code household-context-mismatch}
 * </ul>
 *
 * <p>Fouten worden hier als problem+json weggeschreven (een filter-exception loopt niet door de
 * {@code @RestControllerAdvice}). De strings zijn constants — er wordt geen user-input ge-echo't.
 */
public class HouseholdContextFilter extends OncePerRequestFilter {

  public static final String HEADER = "X-Household-Id";

  @Override
  protected void doFilterInternal(
      HttpServletRequest request, HttpServletResponse response, FilterChain filterChain)
      throws ServletException, IOException {
    Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
    // Security 7: AbstractJwtAuthenticationToken vervangen door JwtAuthenticationToken
    // (getToken() geërfd van AbstractOAuth2TokenAuthenticationToken<Jwt>).
    if (!(authentication instanceof JwtAuthenticationToken jwtAuthentication)) {
      // De security-config laat /api/* niet zonder geldige JWT door; verdedigingslinie.
      filterChain.doFilter(request, response);
      return;
    }
    String householdClaim = jwtAuthentication.getToken().getClaimAsString("hh");
    String header = request.getHeader(HEADER);

    if (header == null || header.isBlank()) {
      writeProblem(
          response,
          HttpStatus.BAD_REQUEST,
          "Bad Request",
          "X-Household-Id header ontbreekt (vereist voor /api-endpoints)",
          "household-context-required");
      return;
    }

    UUID household;
    try {
      household = UUID.fromString(header.trim());
    } catch (IllegalArgumentException e) {
      writeProblem(
          response,
          HttpStatus.BAD_REQUEST,
          "Bad Request",
          "X-Household-Id is geen geldige UUID",
          "household-context-invalid");
      return;
    }

    UUID claimed = parseClaim(householdClaim);
    if (claimed == null || !claimed.equals(household)) {
      writeProblem(
          response,
          HttpStatus.FORBIDDEN,
          "Forbidden",
          "X-Household-Id komt niet overeen met het huishouden in je token",
          "household-context-mismatch");
      return;
    }

    filterChain.doFilter(request, response);
  }

  private static UUID parseClaim(String claim) {
    if (claim == null || claim.isBlank()) {
      return null;
    }
    try {
      return UUID.fromString(claim);
    } catch (IllegalArgumentException e) {
      return null;
    }
  }

  private static void writeProblem(
      HttpServletResponse response, HttpStatus status, String title, String detail, String code)
      throws IOException {
    response.setStatus(status.value());
    response.setContentType("application/problem+json");
    response.setCharacterEncoding("UTF-8");
    response
        .getWriter()
        .write(
            "{\"type\":\"about:blank\",\"title\":\""
                + title
                + "\",\"status\":"
                + status.value()
                + ",\"detail\":\""
                + detail
                + "\",\"code\":\""
                + code
                + "\"}");
  }
}
