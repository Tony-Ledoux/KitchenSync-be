package com.kitchensync.recipe.adapter.in;

import java.security.GeneralSecurityException;
import java.security.KeyFactory;
import java.security.interfaces.RSAPublicKey;
import java.security.spec.X509EncodedKeySpec;
import java.util.Base64;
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
import org.springframework.security.oauth2.jose.jws.SignatureAlgorithm;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationConverter;
import org.springframework.security.web.SecurityFilterChain;

/**
 * Security-config (auth-model, spec §4.7): alle endpoints vereisen een geldig RS256-JWT, behalve
 * {@code /internal/**} (service-to-service; de X-Internal-Secret-check komt met de interne
 * endpoints, slice 4h — de gateway routet /internal/** nergens naar buiten). {@code /admin/**}
 * vereist de role=ADMIN-claim (403 anders).
 *
 * <p>recipe is géén issuer: het decodeert de tokens van auth-service met diens public key ({@code
 * recipe.jwt.public-key-pem}, env {@code JWT_PUBLIC_KEY_PEM}). Zonder geconfigureerde key faalt de
 * app bij start (fail-fast, geen stille 401's). Patroon: inventory slice 3c.
 */
@Configuration
@EnableWebSecurity
public class SecurityConfig {

  private final String publicKeyPem;

  public SecurityConfig(@Value("${recipe.jwt.public-key-pem:}") String publicKeyPem) {
    this.publicKeyPem = publicKeyPem;
  }

  @Bean
  public SecurityFilterChain securityFilterChain(HttpSecurity http) throws Exception {
    http.csrf(csrf -> csrf.disable())
        .sessionManagement(
            session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
        .authorizeHttpRequests(
            auth ->
                auth.requestMatchers("/actuator/health")
                    .permitAll()
                    // /error-forward (DispatcherType.ERROR) moet permitted zijn: een 404 op
                    // een unmapped pad (bv. nog geen controller) forwardt naar /error, en
                    // AuthorizationFilter heeft filterErrorDispatch=true — anonieme 404's
                    // kregen anders 401 i.p.v. 404 (gemeten, slice 4c).
                    .requestMatchers("/error")
                    .permitAll()
                    // /internal/**: geen JWT — de guard is InternalSecretFilter
                    // (X-Internal-Secret), hieronder als FilterRegistrationBean geregistreerd
                    // met lagere order dan deze chain (slice 4h).
                    .requestMatchers("/internal/**")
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

  /**
   * X-Internal-Secret-guard op /internal/** (spec §4.7). Order -102: vóór de securityFilterChain
   * (-100), zodat een interne call niet eerst een JWT-mislukking ziet. Secret uit env {@code
   * INTERNAL_SHARED_SECRET} (leeg → fail-closed: alles 404).
   */
  @Bean
  public FilterRegistrationBean<InternalSecretFilter> internalSecretFilter(
      @Value("${recipe.internal.secret:}") String secret) {
    FilterRegistrationBean<InternalSecretFilter> registration =
        new FilterRegistrationBean<>(new InternalSecretFilter(secret));
    registration.addUrlPatterns("/internal/*");
    registration.setOrder(-102);
    return registration;
  }

  /**
   * Decodeert met de gedeelde public-key van auth-service (RS256). De key is een PEM (X.509) óf
   * single-line base64-DER (compose env_file kan geen multi-line waarden).
   */
  @Bean
  public JwtDecoder jwtDecoder() {
    return NimbusJwtDecoder.withPublicKey(parsePublicKey(publicKeyPem))
        .signatureAlgorithm(SignatureAlgorithm.RS256)
        .build();
  }

  /** Mapt de role-claim (USER|ADMIN) naar ROLE_-authorities (patroon auth-service/inventory). */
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

  /**
   * X-Household-Id ↔ hh-claim validatie op /api/** (spec §4.7). De registratie heeft de default
   * order (LOWEST_PRECEDENCE) en draait daarmee NÁ de security-filterchain: SecurityContextHolder
   * bevat dan al de gevalideerde JWT-authentication.
   */
  @Bean
  public FilterRegistrationBean<HouseholdContextFilter> householdContextFilter() {
    FilterRegistrationBean<HouseholdContextFilter> registration =
        new FilterRegistrationBean<>(new HouseholdContextFilter());
    registration.addUrlPatterns("/api/*");
    return registration;
  }

  /** PEM (met -----BEGIN-markers) of single-line base64 van X.509-DER; leeg/ongeldig → ISE. */
  static RSAPublicKey parsePublicKey(String pemOrBase64) {
    if (pemOrBase64 == null || pemOrBase64.isBlank()) {
      throw new IllegalStateException(
          "recipe.jwt.public-key-pem is niet geconfigureerd: stel JWT_PUBLIC_KEY_PEM in met de"
              + " RS256-public-key van auth-service (dev-sleutels: node"
              + " tools/generate-dev-jwt-keys.mjs)");
    }
    try {
      String der =
          pemOrBase64.contains("-----BEGIN")
              ? pemOrBase64
                  .replace("-----BEGIN PUBLIC KEY-----", "")
                  .replace("-----END PUBLIC KEY-----", "")
                  .replaceAll("\\s", "")
              : pemOrBase64.replaceAll("\\s", "");
      byte[] decoded = Base64.getDecoder().decode(der);
      KeyFactory factory = KeyFactory.getInstance("RSA");
      return (RSAPublicKey) factory.generatePublic(new X509EncodedKeySpec(decoded));
    } catch (GeneralSecurityException | IllegalArgumentException e) {
      throw new IllegalStateException("Ongeldige RS256-public-key in recipe.jwt.public-key-pem", e);
    }
  }
}
