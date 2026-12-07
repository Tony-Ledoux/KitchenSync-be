package com.kitchensync.auth.adapter.in;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpStatus;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.factory.PasswordEncoderFactories;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.HttpStatusEntryPoint;

/**
 * Security-config (auth-model, spec §4.7 — JWT-trust-retrofit fase 5-slice 0): alle endpoints
 * vereisen een gateway-authenticatie (headers + {@code X-Gateway-Secret}, {@link
 * GatewayClaimsFilter}), behalve register/login/refresh/logout/invite-accept (geen identificatie
 * bekend). /admin/** vereist ROLE_ADMIN (403 anders).
 *
 * <p>Auth-service is de token-issuer maar decodeert GEEN RS256 meer (fase 5): de gateway valideert
 * één keer en stuurt de claims door als headers. Zelfde patroon als inventory/recipe/menu/shopping
 * — auth was de laatste service met een eigen decode-pad.
 */
@Configuration
@EnableWebSecurity
public class SecurityConfig {

  private final String gatewaySecret;

  public SecurityConfig(@Value("${auth.gateway.secret:}") String gatewaySecret) {
    this.gatewaySecret = gatewaySecret;
  }

  @Bean
  public SecurityFilterChain securityFilterChain(HttpSecurity http) throws Exception {
    http.csrf(csrf -> csrf.disable())
        .sessionManagement(
            session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
        // JWT-trust-retrofit (fase 5-slice 0): gateway-headers → SecurityContext zodra de
        // X-Gateway-Secret klopt. INSIDE de chain via
        // addFilterBefore(AnonymousAuthenticationFilter)
        // — NIET als losse FilterRegistrationBean: Security 7's SecurityContextHolderFilter laadt
        // aan het begin van de chain een verse (lege, stateless) context en overschrijft een
        // buiten-de-chain gezette authenticatie stilzwijgend (403 ondanks geldige headers; §8.50).
        .addFilterBefore(
            new GatewayClaimsFilter(gatewaySecret),
            org.springframework.security.web.authentication.AnonymousAuthenticationFilter.class)
        // Zonder deze entry point geeft Security 7 een 403 (AccessDenied) voor niet-
        // geauthenticeerde requests — §4.7 wil "geen geldige auth → 401" (§8.51).
        .exceptionHandling(
            handling ->
                handling.authenticationEntryPoint(
                    new HttpStatusEntryPoint(HttpStatus.UNAUTHORIZED)))
        .authorizeHttpRequests(
            auth ->
                auth.requestMatchers(
                        "/auth/register",
                        "/auth/login",
                        "/auth/refresh",
                        "/auth/logout",
                        "/invites/accept")
                    .permitAll()
                    // /internal/**: geen JWT/gateway-headers — de guard is InternalSecretFilter
                    // (X-Internal-Secret), als FilterRegistrationBean order -102 vóór deze chain.
                    // Zonder permitAll hier faalt de interne call op authenticated() → 401.
                    .requestMatchers("/internal/**")
                    .permitAll()
                    // §8.52: de 403 van AccessDeniedHandlerImpl forwardt naar /error; zonder
                    // permitAll draait de chain op de ERROR-dispatch anoniem → entry-point-401
                    // overschrijft de oorspronkelijke 403 (gemeten, fase 6 security-review:
                    // USER op /admin/** gaf 401 i.p.v. 403).
                    .requestMatchers("/error")
                    .permitAll()
                    // NB: /v3/api-docs.yaml is een zusterpad van /v3/api-docs/** — expliciet noemen
                    .requestMatchers(
                        "/v3/api-docs",
                        "/v3/api-docs/**",
                        "/v3/api-docs.yaml",
                        "/swagger-ui/**",
                        "/swagger-ui.html",
                        "/actuator/health")
                    .permitAll()
                    .requestMatchers("/admin/**")
                    .hasAuthority("ROLE_ADMIN")
                    .anyRequest()
                    .authenticated());
    return http.build();
  }

  @Bean
  public PasswordEncoder passwordEncoder() {
    return PasswordEncoderFactories.createDelegatingPasswordEncoder();
  }

  /**
   * X-Internal-Secret-guard op /internal/** (spec §4.7; fase 5: diet-profiles-endpoint). Order
   * -102: vóór de security-chain (-100). Secret uit env {@code INTERNAL_SHARED_SECRET} (leeg →
   * fail-closed: alles 404).
   */
  @Bean
  public FilterRegistrationBean<InternalSecretFilter> internalSecretFilter(
      @Value("${auth.internal.secret:}") String secret) {
    FilterRegistrationBean<InternalSecretFilter> registration =
        new FilterRegistrationBean<>(new InternalSecretFilter(secret));
    registration.addUrlPatterns("/internal/*");
    registration.setOrder(-102);
    return registration;
  }
}
