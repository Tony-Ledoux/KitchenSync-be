package com.kitchensync.gateway;

import com.nimbusds.jose.crypto.RSASSAVerifier;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.interfaces.RSAPublicKey;
import java.security.spec.X509EncodedKeySpec;
import java.time.Instant;
import java.util.Base64;
import java.util.Date;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.cloud.gateway.filter.GatewayFilterChain;
import org.springframework.cloud.gateway.filter.GlobalFilter;
import org.springframework.core.Ordered;
import org.springframework.core.io.buffer.DataBuffer;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.server.reactive.ServerHttpRequest;
import org.springframework.http.server.reactive.ServerHttpResponse;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;

/**
 * JWT-trust (fase 5, hybride gateway-model — gebruikersbeslissing dec 2026, spec §10): de gateway
 * is de ENIGE plek die het RS256-access-token valideert (signatuur + expiry) en stuurt de claims
 * daarna door als headers ({@code X-User-Id}, {@code X-Household-Id}, {@code X-Role}) plus {@code
 * X-Gateway-Secret}. Services trusten die headers + secret-guard en decoderen zelf niet meer.
 *
 * <p>V8 (gebruikersbeslissing): inkomende identiteits-headers ({@code X-User-Id}, {@code
 * X-Household-Id}, {@code X-Role}, {@code X-Gateway-Secret}) worden ALTIJD gestript vóór injectie —
 * spoofing-bypass van externe requests is zo dicht. Het originele Authorization-header wordt niet
 * doorgestuurt (services decoderen niet meer; een doorge-stuurd token is nutteloos en lekt).
 *
 * <p>Open poorten (geen token nodig, spec §4.1): register/login/refresh/logout en invite-accept.
 * {@code /admin/**} vereist role=ADMIN uit het GEVALIDEERDE token (403 anders).
 *
 * <p>Fail-closed: ontbreekt/is-fout de public key, dan antwoorden protected requests met 500
 * ({@code gateway-misconfigured}) — nooit stilzwijgend doorlaten.
 */
@Component
public class JwtAuthGlobalFilter implements GlobalFilter, Ordered {

  private static final Logger log = LoggerFactory.getLogger(JwtAuthGlobalFilter.class);

  static final String USER_ID_HEADER = "X-User-Id";
  static final String HOUSEHOLD_ID_HEADER = "X-Household-Id";
  static final String ROLE_HEADER = "X-Role";
  static final String GATEWAY_SECRET_HEADER = "X-Gateway-Secret";

  /** Open poorten (spec §4.1 + auth-permitAll-list): geen identificatie bekend. */
  private static final String[] OPEN_PATHS = {
    "/auth/register", "/auth/login", "/auth/refresh", "/auth/logout", "/invites/accept"
  };

  private final String publicKeyPem;
  private final String gatewaySecret;

  /**
   * Lazy geparsed (de smoke-test laadt de context zonder key; protected requests falen dan 500).
   */
  private volatile RSAPublicKey publicKey;

  public JwtAuthGlobalFilter(
      @Value("${gateway.jwt.public-key-pem:}") String publicKeyPem,
      @Value("${gateway.secret:}") String gatewaySecret) {
    this.publicKeyPem = publicKeyPem;
    this.gatewaySecret = gatewaySecret;
  }

  @Override
  public int getOrder() {
    // Na de rate-limiter (die goedkoper is), vóór de routing-filters.
    return Ordered.HIGHEST_PRECEDENCE + 10;
  }

  @Override
  public Mono<Void> filter(ServerWebExchange exchange, GatewayFilterChain chain) {
    String path = exchange.getRequest().getURI().getPath();
    if (isOpen(path)) {
      // Ook op open poorten: identiteits-headers strippen (V8), anders geen auth-check.
      return chain.filter(stripIdentityHeaders(exchange));
    }

    String auth = exchange.getRequest().getHeaders().getFirst(HttpHeaders.AUTHORIZATION);
    if (auth == null || !auth.startsWith("Bearer ")) {
      return problem(exchange, HttpStatus.UNAUTHORIZED, "missing-token", "Bearer-token ontbreekt");
    }

    SignedJWT token;
    try {
      token = SignedJWT.parse(auth.substring("Bearer ".length()));
    } catch (java.text.ParseException e) {
      return problem(
          exchange, HttpStatus.UNAUTHORIZED, "invalid-token", "Token is geen geldig JWT");
    }

    try {
      if (!token.verify(verifier())) {
        return problem(exchange, HttpStatus.UNAUTHORIZED, "invalid-token", "Signatuur ongeldig");
      }
    } catch (GeneralSecurityException | IllegalStateException e) {
      // Key ontbreekt/is kapot: fail-closed met 500 — nooit stilzwijgend doorlaten.
      return problem(
          exchange,
          HttpStatus.INTERNAL_SERVER_ERROR,
          "gateway-misconfigured",
          "Signatuurverificatie niet mogelijk: " + e.getMessage());
    } catch (com.nimbusds.jose.JOSEException e) {
      return problem(
          exchange, HttpStatus.UNAUTHORIZED, "invalid-token", "Signatuurverificatie mislukt");
    }

    JWTClaimsSet claims;
    try {
      claims = token.getJWTClaimsSet();
    } catch (java.text.ParseException e) {
      return problem(exchange, HttpStatus.UNAUTHORIZED, "invalid-token", "Claims onleesbaar");
    }
    Date exp = claims.getExpirationTime();
    if (exp == null || exp.toInstant().isBefore(Instant.now())) {
      return problem(exchange, HttpStatus.UNAUTHORIZED, "expired-token", "Token is verlopen");
    }

    String role;
    try {
      role = claims.getStringClaim("role");
    } catch (java.text.ParseException e) {
      role = null;
    }
    if (path.startsWith("/admin/") && !"ADMIN".equals(role)) {
      return problem(exchange, HttpStatus.FORBIDDEN, "admin-required", "/admin/** vereist ADMIN");
    }

    return chain.filter(injectClaims(exchange, claims));
  }

  /**
   * Één mutate-pas: identiteits-headers strippen (V8), claims uit het gevalideerde token
   * injecteren, Authorization weghalen (services decoderen niet meer).
   */
  private ServerWebExchange injectClaims(ServerWebExchange exchange, JWTClaimsSet claims) {
    String roleValue;
    String householdValue;
    try {
      roleValue = claims.getStringClaim("role");
      householdValue = claims.getStringClaim("hh");
    } catch (java.text.ParseException e) {
      roleValue = null;
      householdValue = null;
    }
    final String role = roleValue;
    final String household = householdValue;
    ServerHttpRequest mutated =
        exchange
            .getRequest()
            .mutate()
            .headers(
                headers -> {
                  // V8: eerst alles strippen wat een externrequest zou kunnen meesturen.
                  headers.remove(USER_ID_HEADER);
                  headers.remove(HOUSEHOLD_ID_HEADER);
                  headers.remove(ROLE_HEADER);
                  headers.remove(GATEWAY_SECRET_HEADER);
                  // Het originele token doorstuurt is nutteloos (services decoderen niet meer).
                  headers.remove(HttpHeaders.AUTHORIZATION);
                  // Claims uit het GEVALIDEERDE token injecteren.
                  headers.set(USER_ID_HEADER, claims.getSubject());
                  headers.set(ROLE_HEADER, role == null ? "" : role);
                  if (household != null) {
                    headers.set(HOUSEHOLD_ID_HEADER, household);
                  }
                  if (gatewaySecret != null && !gatewaySecret.isBlank()) {
                    headers.set(GATEWAY_SECRET_HEADER, gatewaySecret);
                  }
                })
            .build();
    return exchange.mutate().request(mutated).build();
  }

  /** V8: identiteits-headers van externe requests altijd strippen (spoofing-bypass dicht). */
  private ServerWebExchange stripIdentityHeaders(ServerWebExchange exchange) {
    ServerHttpRequest stripped =
        exchange
            .getRequest()
            .mutate()
            .headers(
                headers -> {
                  headers.remove(USER_ID_HEADER);
                  headers.remove(HOUSEHOLD_ID_HEADER);
                  headers.remove(ROLE_HEADER);
                  headers.remove(GATEWAY_SECRET_HEADER);
                })
            .build();
    return exchange.mutate().request(stripped).build();
  }

  private static boolean isOpen(String path) {
    for (String open : OPEN_PATHS) {
      if (path.equals(open)) {
        return true;
      }
    }
    return false;
  }

  private RSASSAVerifier verifier() throws GeneralSecurityException {
    RSAPublicKey key = publicKey;
    if (key == null) {
      key = parsePublicKey(publicKeyPem);
      this.publicKey = key;
    }
    return new RSASSAVerifier(key);
  }

  /**
   * Publieke key uit config: PEM met/of zonder BEGIN/END-regels, of kaal base64 (dev-jwt.env-
   * patroon; zelfde parsing als auth-service {@code JwtTokenIssuer}).
   */
  static RSAPublicKey parsePublicKey(String pem) throws GeneralSecurityException {
    if (pem == null || pem.isBlank()) {
      throw new IllegalStateException("gateway.jwt.public-key-pem ontbreekt");
    }
    String base64 =
        pem.replace("-----BEGIN PUBLIC KEY-----", "")
            .replace("-----END PUBLIC KEY-----", "")
            .replaceAll("\\s", "");
    byte[] der = Base64.getDecoder().decode(base64);
    return (RSAPublicKey)
        java.security.KeyFactory.getInstance("RSA").generatePublic(new X509EncodedKeySpec(der));
  }

  /** RFC-7807-problem+json (spec §4.7): code + detail; status op de wire. */
  private Mono<Void> problem(
      ServerWebExchange exchange, HttpStatus status, String code, String detail) {
    ServerHttpResponse response = exchange.getResponse();
    response.setStatusCode(status);
    response.getHeaders().setContentType(MediaType.APPLICATION_PROBLEM_JSON);
    String body =
        """
        {"type":"about:blank","title":"%s","status":%d,"code":"%s","detail":"%s"}"""
            .formatted(status.getReasonPhrase(), status.value(), code, detail);
    DataBuffer buffer = response.bufferFactory().wrap(body.getBytes(StandardCharsets.UTF_8));
    return response.writeWith(Mono.just(buffer));
  }
}
