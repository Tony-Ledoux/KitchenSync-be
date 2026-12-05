package com.kitchensync.auth.adapter.in;

import com.kitchensync.auth.application.JwtTokenIssuer;
import java.util.Collection;
import java.util.List;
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

  public SecurityConfig(JwtTokenIssuer jwtIssuer) {
    this.jwtIssuer = jwtIssuer;
  }

  @Bean
  public SecurityFilterChain securityFilterChain(HttpSecurity http) throws Exception {
    http.csrf(csrf -> csrf.disable())
        .sessionManagement(
            session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
        .authorizeHttpRequests(
            auth ->
                auth.requestMatchers(
                        "/auth/register",
                        "/auth/login",
                        "/auth/refresh",
                        "/auth/logout",
                        "/invites/accept")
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
}
