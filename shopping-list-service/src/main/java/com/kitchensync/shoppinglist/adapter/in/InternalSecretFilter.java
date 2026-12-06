package com.kitchensync.shoppinglist.adapter.in;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * X-Internal-Secret-guard op /internal/** (spec §4.7: service-to-service; van buitenaf 404 — de
 * gateway routet /internal/** nergens naar buiten). De shared secret komt uit env {@code
 * INTERNAL_SHARED_SECRET}; leeg = de guard wijst ALLES af (fail-closed — liever kapot dan lek).
 * Registratie in {@link SecurityConfig} (FilterRegistrationBean met lagere order dan de
 * security-chain, zodat een interne call niet eerst een JWT-mislukking ziet).
 */
public class InternalSecretFilter extends OncePerRequestFilter {

  public static final String HEADER = "X-Internal-Secret";

  private final String expectedSecret;

  public InternalSecretFilter(String expectedSecret) {
    this.expectedSecret = expectedSecret;
  }

  @Override
  protected void doFilterInternal(
      HttpServletRequest request, HttpServletResponse response, FilterChain filterChain)
      throws ServletException, IOException {
    String provided = request.getHeader(HEADER);
    if (expectedSecret == null || expectedSecret.isBlank() || !expectedSecret.equals(provided)) {
      response.setStatus(HttpServletResponse.SC_NOT_FOUND);
      response.setContentType("application/problem+json");
      response
          .getWriter()
          .write(
              "{\"type\":\"about:blank\",\"title\":\"Not Found\",\"status\":404,"
                  + "\"detail\":\"Endpoint niet beschikbaar\",\"code\":\"internal-forbidden\"}");
      return;
    }
    filterChain.doFilter(request, response);
  }
}
