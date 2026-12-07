package com.kitchensync.shoppinglist.adapter.in;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.web.SecurityFilterChain;

/**
 * Security-config (auth-model, spec §4.7 — fase 5 JWT-trust, hybride gateway-model): alle endpoints
 * vereisen gateway-authenticatie (headers + {@code X-Gateway-Secret}, {@link GatewayClaimsFilter}),
 * behalve {@code /internal/**} (service-to-service; de guard is {@link InternalSecretFilter}, order
 * -102 vóór deze chain). {@code /admin/**} vereist ROLE_ADMIN (403 anders). Shopping-list decodeert
 * géén RS256 — de gateway valideert één keer.
 *
 * <p><b>Belangrijk (gemeten, fase 5)</b>: {@link GatewayClaimsFilter} draait INSIDE de
 * security-chain ({@code addFilterBefore(AnonymousAuthenticationFilter)}), NIET als losse
 * FilterRegistrationBean — Security 7's {@code SecurityContextHolderFilter} overschrijft anders een
 * buiten-de-chain gezette context (403 ondanks geldige headers; AGENTS §8.50). Expliciete
 * 401-entry-point (§8.51) + {@code /error} permitAll (§8.52) zijn de twee andere
 * Security-7-fallbacks.
 */
@Configuration
@EnableWebSecurity
public class SecurityConfig {

  private final String gatewaySecret;

  public SecurityConfig(@Value("${shopping-list.gateway.secret:}") String gatewaySecret) {
    this.gatewaySecret = gatewaySecret;
  }

  @Bean
  public SecurityFilterChain securityFilterChain(HttpSecurity http) throws Exception {
    http.csrf(csrf -> csrf.disable())
        .sessionManagement(
            session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
        // Headers → SecurityContext, VÓÓR anonymous/authorization (§8.50).
        .addFilterBefore(
            new GatewayClaimsFilter(gatewaySecret),
            org.springframework.security.web.authentication.AnonymousAuthenticationFilter.class)
        // §8.51: zonder resource-server is de default-entry-point een 403 — explict 401 houden.
        .exceptionHandling(
            handling ->
                handling.authenticationEntryPoint(
                    new org.springframework.security.web.authentication.HttpStatusEntryPoint(
                        org.springframework.http.HttpStatus.UNAUTHORIZED)))
        .authorizeHttpRequests(
            auth ->
                auth.requestMatchers("/actuator/health")
                    .permitAll()
                    // §8.52: /error-forward moet permitted zijn (sendError forwardt hierheen).
                    .requestMatchers("/error")
                    .permitAll()
                    // /internal/**: geen gateway-auth — de guard is InternalSecretFilter
                    // (X-Internal-Secret), hieronder als FilterRegistrationBean geregistreerd.
                    .requestMatchers("/internal/**")
                    .permitAll()
                    // OpenAPI/Swagger (fase 6: docs/api-snapshots): zusterpad /v3/api-docs.yaml
                    // expliciet noemen (§8.9-patroon — anders 401).
                    .requestMatchers(
                        "/v3/api-docs",
                        "/v3/api-docs/**",
                        "/v3/api-docs.yaml",
                        "/swagger-ui/**",
                        "/swagger-ui.html")
                    .permitAll()
                    .requestMatchers("/admin/**")
                    .hasAuthority("ROLE_ADMIN")
                    .anyRequest()
                    .authenticated());
    return http.build();
  }

  /**
   * X-Internal-Secret-guard op /internal/** (spec §4.7). Order -102: vóór de securityFilterChain
   * (-100). Secret uit env {@code INTERNAL_SHARED_SECRET} (leeg → fail-closed: alles 404).
   */
  @Bean
  public FilterRegistrationBean<InternalSecretFilter> internalSecretFilter(
      @Value("${shopping-list.internal.secret:}") String secret) {
    FilterRegistrationBean<InternalSecretFilter> registration =
        new FilterRegistrationBean<>(new InternalSecretFilter(secret));
    registration.addUrlPatterns("/internal/*");
    registration.setOrder(-102);
    return registration;
  }
}
