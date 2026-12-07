package com.kitchensync.inventory.adapter.in;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.web.SecurityFilterChain;

/**
 * Security-config (auth-model, spec §4.7 — JWT-trust-retrofit fase 5-slice 0): alle endpoints
 * vereisen een gateway-authenticatie (headers + {@code X-Gateway-Secret}, {@link
 * GatewayClaimsFilter}), behalve {@code /internal/**} (service-to-service; de X-Internal-Secret-
 * check komt met de interne endpoints, slice 3h). {@code /admin/**} vereist de ROLE_ADMIN-authority
 * (403 anders).
 *
 * <p>Inventory is géén issuer én decodeert géén RS256 meer (fase 5-slice 0): de gateway valideert
 * één keer en stuurt de claims door als headers. Geen RS256-decode meer in deze service.
 *
 * <p><b>Belangrijk (gemeten, fase 5)</b>: {@link GatewayClaimsFilter} draait INSIDE de security-
 * chain ({@code addFilterBefore(AnonymousAuthenticationFilter)}), NIET als losse
 * FilterRegistrationBean vóór de chain. Reden: Security 7's {@code SecurityContextHolderFilter}
 * laadt aan het begin van de chain een verse context uit de (lege, stateless) repository — een
 * context die een buiten-de-chain-filter eerder zette werd stilzwijgend overschreven (403 ondanks
 * geldige headers; de filter self-out "gezet" maar de chain zag anonymous).
 */
@Configuration
@EnableWebSecurity
public class SecurityConfig {

  private final String gatewaySecret;

  public SecurityConfig(@Value("${inventory.gateway.secret:}") String gatewaySecret) {
    this.gatewaySecret = gatewaySecret;
  }

  @Bean
  public SecurityFilterChain securityFilterChain(HttpSecurity http) throws Exception {
    http.csrf(csrf -> csrf.disable())
        .sessionManagement(
            session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
        // JWT-trust (fase 5-slice 0): headers → SecurityContext, VÓÓR anonymous/authorization.
        // Zowel de filter-instance als een losse registration vermijden: een filter BUITEN de
        // chain zou door SecurityContextHolderFilter overschreven worden — zie class-javadoc.
        .addFilterBefore(
            new GatewayClaimsFilter(gatewaySecret),
            org.springframework.security.web.authentication.AnonymousAuthenticationFilter.class)
        // Zonder deze entry point geeft Security 7 een 403 (AccessDenied) voor niet-
        // geauthenticeerde requests — vóór de retrofit gaf de BearerTokenAuthenticationEntryPoint
        // (uit oauth2ResourceServer) een 401. Expliciet 401 houden (§4.7: geen geldige auth → 401).
        .exceptionHandling(
            handling ->
                handling.authenticationEntryPoint(
                    new org.springframework.security.web.authentication.HttpStatusEntryPoint(
                        org.springframework.http.HttpStatus.UNAUTHORIZED)))
        .authorizeHttpRequests(
            auth ->
                auth.requestMatchers("/actuator/health")
                    .permitAll()
                    // /error-forward (DispatcherType.ERROR) moet permitted zijn: sendError (bv.
                    // een 403 van de accessDeniedHandler) forwardt naar /error, en de
                    // security-chain draait op de ERROR-dispatch opnieuw — maar OncePerRequest-
                    // filters (GatewayClaimsFilter) slaan die over → anonieme /error → 401
                    // overschreef de oorspronkelijke 403. Zelfde fix als recipe slice 4c (§8.44).
                    .requestMatchers("/error")
                    .permitAll()
                    // /internal/**: geen JWT — de guard is InternalSecretFilter
                    // (X-Internal-Secret), hieronder als FilterRegistrationBean geregistreerd
                    // met lagere order dan deze chain (slice 3h).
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
   * (-100), zodat een interne call niet eerst een JWT-mislukking ziet. Secret uit env {@code
   * INTERNAL_SHARED_SECRET} (leeg → fail-closed: alles 404).
   */
  @Bean
  public FilterRegistrationBean<InternalSecretFilter> internalSecretFilter(
      @Value("${inventory.internal.secret:}") String secret) {
    FilterRegistrationBean<InternalSecretFilter> registration =
        new FilterRegistrationBean<>(new InternalSecretFilter(secret));
    registration.addUrlPatterns("/internal/*");
    registration.setOrder(-102);
    return registration;
  }
}
