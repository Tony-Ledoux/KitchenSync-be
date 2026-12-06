package com.kitchensync.auth.adapter.in;

import com.kitchensync.auth.application.JwtTokenIssuer;
import java.util.Collection;
import java.util.List;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.convert.converter.Converter;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.crypto.factory.PasswordEncoderFactories;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.jose.jws.SignatureAlgorithm;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationConverter;
import org.springframework.security.web.SecurityFilterChain;

/**
 * Security-config (auth-model, spec §4.7): alle endpoints vereisen een geldig JWT, behalve
 * register/login/invite-accept (geen identificatie bekend). /admin/** vereist role=ADMIN-claim (403
 * anders). De auth-service is tevens token-issuer en decodeert met zijn eigen public key (RS256).
 */
@Configuration
@EnableWebSecurity
public class SecurityConfig {

  private final JwtTokenIssuer jwtIssuer;

  private final String gatewaySecret;

  public SecurityConfig(
      JwtTokenIssuer jwtIssuer, @Value("${auth.gateway.secret:}") String gatewaySecret) {
    this.jwtIssuer = jwtIssuer;
    this.gatewaySecret = gatewaySecret;
  }

  @Bean
  public SecurityFilterChain securityFilterChain(HttpSecurity http) throws Exception {
    http.csrf(csrf -> csrf.disable())
        .sessionManagement(
            session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
        // JWT-trust-retrofit (fase 5-slice 0): gateway-headers → SecurityContext zodra de
        // X-Gateway-Secret klopt (auth kan ook achter de gateway draaien). INSIDE de chain via
        // addFilterBefore(AnonymousAuthenticationFilter) — NIET als losse FilterRegistrationBean:
        // Security 7's SecurityContextHolderFilter laadt aan het begin van de chain een verse
        // (lege, stateless) context en overschrijft een buiten-de-chain gezette authenticatie
        // stilzwijgend (403 ondanks geldige headers; gemeten in inventory, zie AGENTS §8).
        // RS256-bearer decode blijft leidend: de filter vult alleen aan als er nog geen
        // authenticatie is (bearer-filter draait eerder in de chain).
        .addFilterBefore(
            new GatewayClaimsFilter(gatewaySecret),
            org.springframework.security.web.authentication.AnonymousAuthenticationFilter.class)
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
                    .authenticated())
        .oauth2ResourceServer(
            oauth ->
                oauth.jwt(
                    jwt ->
                        jwt.decoder(jwtDecoder())
                            .jwtAuthenticationConverter(jwtAuthenticationConverter())));
    return http.build();
  }

  /** Decodeert met de eigen public key van de issuer (RS256). */
  @Bean
  public JwtDecoder jwtDecoder() {
    return NimbusJwtDecoder.withPublicKey(jwtIssuer.publicKey())
        .signatureAlgorithm(SignatureAlgorithm.RS256)
        .build();
  }

  /** Mapt de role-claim (USER|ADMIN) naar ROLE_-authorities (gateway doet idem). */
  @Bean
  public JwtAuthenticationConverter jwtAuthenticationConverter() {
    Converter<Jwt, Collection<GrantedAuthority>> authorities =
        jwt -> {
          String role = jwt.getClaimAsString("role");
          if (role == null) {
            return List.of();
          }
          return List.of(new SimpleGrantedAuthority("ROLE_" + role));
        };
    JwtAuthenticationConverter converter = new JwtAuthenticationConverter();
    converter.setJwtGrantedAuthoritiesConverter(authorities::convert);
    return converter;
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
