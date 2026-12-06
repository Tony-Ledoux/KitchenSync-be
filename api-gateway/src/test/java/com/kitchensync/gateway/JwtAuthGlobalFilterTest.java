package com.kitchensync.gateway;

import static org.assertj.core.api.Assertions.assertThat;

import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.time.Instant;
import java.util.Base64;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.mock.http.server.reactive.MockServerHttpRequest;
import org.springframework.mock.http.server.reactive.MockServerHttpResponse;
import org.springframework.mock.web.server.MockServerWebExchange;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;

/**
 * JWT-trust-retrofit fase 5 (V8 + hybride gateway-model): de gateway valideert RS256 één keer en
 * injecteert claims als headers; inkomende identiteits-headers worden altijd gestript (spoofing-
 * bypass dicht); open poorten laten anoniem door; /admin/** vereist ADMIN; fail-closed zonder key.
 */
class JwtAuthGlobalFilterTest {

  private static KeyPair keyPair;
  private static String publicKeyPem;

  private static final String SECRET = "test-gateway-secret";
  private static final UUID HH = UUID.randomUUID();

  @BeforeAll
  static void keys() throws Exception {
    keyPair = KeyPairGenerator.getInstance("RSA").generateKeyPair();
    publicKeyPem = Base64.getEncoder().encodeToString(keyPair.getPublic().getEncoded());
  }

  private JwtAuthGlobalFilter filter() {
    return new JwtAuthGlobalFilter(publicKeyPem, SECRET);
  }

  private JwtAuthGlobalFilter filterWithoutKey() {
    return new JwtAuthGlobalFilter("", SECRET);
  }

  private String token(String role, Instant exp) {
    return TestTokens.sign(keyPair, UUID.randomUUID().toString(), role, HH.toString(), exp);
  }

  /**
   * Voert de filter uit; geeft de exchange terug die aan de chain is doorgegeven (null =
   * geblokeerd).
   */
  private ServerWebExchange run(
      JwtAuthGlobalFilter filter, MockServerHttpRequest.BaseBuilder<?> request) {
    AtomicReference<ServerWebExchange> passed = new AtomicReference<>();
    MockServerWebExchange exchange = MockServerWebExchange.from(request);
    filter
        .filter(
            exchange,
            ex -> {
              passed.set(ex);
              return Mono.empty();
            })
        .block();
    return passed.get();
  }

  /** Voert de filter uit; geeft de response terug (status/body bij geblokkeerde requests). */
  private MockServerHttpResponse runResponse(
      JwtAuthGlobalFilter filter, MockServerHttpRequest.BaseBuilder<?> request) {
    MockServerWebExchange exchange = MockServerWebExchange.from(request);
    filter.filter(exchange, ex -> Mono.empty()).block();
    return exchange.getResponse();
  }

  // --- Geen/ongeldig token → 401 ---

  @Test
  void apiWithoutTokenIs401() {
    MockServerHttpResponse response =
        runResponse(filter(), MockServerHttpRequest.get("/api/items"));
    assertThat(response.getStatusCode().value()).isEqualTo(401);
  }

  @Test
  void garbageTokenIs401() {
    MockServerHttpResponse response =
        runResponse(
            filter(),
            MockServerHttpRequest.get("/api/items").header("Authorization", "Bearer niet-een-jwt"));
    assertThat(response.getStatusCode().value()).isEqualTo(401);
  }

  @Test
  void tokenSignedWithWrongKeyIs401() throws Exception {
    KeyPair other = KeyPairGenerator.getInstance("RSA").generateKeyPair();
    String foreign =
        TestTokens.sign(
            other,
            UUID.randomUUID().toString(),
            "USER",
            HH.toString(),
            Instant.now().plusSeconds(300));
    MockServerHttpResponse response =
        runResponse(
            filter(),
            MockServerHttpRequest.get("/api/items").header("Authorization", "Bearer " + foreign));
    assertThat(response.getStatusCode().value()).isEqualTo(401);
  }

  @Test
  void expiredTokenIs401() {
    MockServerHttpResponse response =
        runResponse(
            filter(),
            MockServerHttpRequest.get("/api/items")
                .header(
                    "Authorization", "Bearer " + token("USER", Instant.now().minusSeconds(60))));
    assertThat(response.getStatusCode().value()).isEqualTo(401);
  }

  // --- Geldig token → headers geïnjecteerd, door naar de chain ---

  @Test
  void validTokenInjectsClaimHeaders() {
    ServerWebExchange passed =
        run(
            filter(),
            MockServerHttpRequest.get("/api/items")
                .header(
                    "Authorization", "Bearer " + token("USER", Instant.now().plusSeconds(300))));

    assertThat(passed).isNotNull();
    var headers = passed.getRequest().getHeaders();
    assertThat(headers.getFirst(JwtAuthGlobalFilter.USER_ID_HEADER)).isNotBlank();
    assertThat(headers.getFirst(JwtAuthGlobalFilter.ROLE_HEADER)).isEqualTo("USER");
    assertThat(headers.getFirst(JwtAuthGlobalFilter.HOUSEHOLD_ID_HEADER)).isEqualTo(HH.toString());
    assertThat(headers.getFirst(JwtAuthGlobalFilter.GATEWAY_SECRET_HEADER)).isEqualTo(SECRET);
    // Het originele token gaat NIET door (services decoderen niet meer).
    assertThat(headers.getFirst("Authorization")).isNull();
  }

  @Test
  void spoofedIdentityHeadersAreStrippedAndReplaced() {
    // V8: een externrequest dat probeert te spoofen krijgt gestrippe headers + verse injectie.
    ServerWebExchange passed =
        run(
            filter(),
            MockServerHttpRequest.get("/api/items")
                .header("Authorization", "Bearer " + token("USER", Instant.now().plusSeconds(300)))
                .header(JwtAuthGlobalFilter.USER_ID_HEADER, UUID.randomUUID().toString())
                .header(JwtAuthGlobalFilter.ROLE_HEADER, "ADMIN")
                .header(JwtAuthGlobalFilter.GATEWAY_SECRET_HEADER, "evil-secret"));

    var headers = passed.getRequest().getHeaders();
    assertThat(headers.getFirst(JwtAuthGlobalFilter.ROLE_HEADER)).isEqualTo("USER");
    assertThat(headers.getFirst(JwtAuthGlobalFilter.GATEWAY_SECRET_HEADER)).isEqualTo(SECRET);
  }

  @Test
  void spoofedHeadersWithoutTokenAreStill401() {
    // Zonder token trust de gateway geen headers — ook al staan ze er.
    MockServerHttpResponse response =
        runResponse(
            filter(),
            MockServerHttpRequest.get("/api/items")
                .header(JwtAuthGlobalFilter.USER_ID_HEADER, UUID.randomUUID().toString())
                .header(JwtAuthGlobalFilter.GATEWAY_SECRET_HEADER, SECRET));
    assertThat(response.getStatusCode().value()).isEqualTo(401);
  }

  // --- Open poorten ---

  @Test
  void openPathsPassWithoutToken() {
    for (String path : new String[] {"/auth/login", "/auth/register", "/invites/accept"}) {
      ServerWebExchange passed = run(filter(), MockServerHttpRequest.post(path));
      assertThat(passed).as("open pad %s gaat door", path).isNotNull();
    }
  }

  @Test
  void openPathsStripSpoofedHeaders() {
    ServerWebExchange passed =
        run(
            filter(),
            MockServerHttpRequest.post("/auth/login")
                .header(JwtAuthGlobalFilter.GATEWAY_SECRET_HEADER, "evil"));
    assertThat(passed.getRequest().getHeaders().getFirst(JwtAuthGlobalFilter.GATEWAY_SECRET_HEADER))
        .isNull();
  }

  // --- /admin/** ---

  @Test
  void userOnAdminPathIs403() {
    MockServerHttpResponse response =
        runResponse(
            filter(),
            MockServerHttpRequest.get("/admin/products")
                .header(
                    "Authorization", "Bearer " + token("USER", Instant.now().plusSeconds(300))));
    assertThat(response.getStatusCode().value()).isEqualTo(403);
  }

  @Test
  void adminOnAdminPathPasses() {
    ServerWebExchange passed =
        run(
            filter(),
            MockServerHttpRequest.get("/admin/products")
                .header(
                    "Authorization", "Bearer " + token("ADMIN", Instant.now().plusSeconds(300))));
    assertThat(passed).isNotNull();
    assertThat(passed.getRequest().getHeaders().getFirst(JwtAuthGlobalFilter.ROLE_HEADER))
        .isEqualTo("ADMIN");
  }

  // --- Fail-closed ---

  @Test
  void missingPublicKeyIs500NotPassThrough() {
    MockServerHttpResponse response =
        runResponse(
            filterWithoutKey(),
            MockServerHttpRequest.get("/api/items")
                .header(
                    "Authorization", "Bearer " + token("USER", Instant.now().plusSeconds(300))));
    assertThat(response.getStatusCode().value()).isEqualTo(500);
  }

  /** Test-hulp: RS256-token tekenen (nimbus; zelfde algoritme als auth-service JwtTokenIssuer). */
  static final class TestTokens {
    private TestTokens() {}

    static String sign(KeyPair pair, String sub, String role, String householdId, Instant exp) {
      try {
        var claims =
            new com.nimbusds.jwt.JWTClaimsSet.Builder()
                .subject(sub)
                .claim("role", role)
                .expirationTime(java.util.Date.from(exp));
        if (householdId != null) {
          claims.claim("hh", householdId);
        }
        var signer = new com.nimbusds.jose.crypto.RSASSASigner(pair.getPrivate());
        var jwt =
            new com.nimbusds.jwt.SignedJWT(
                new com.nimbusds.jose.JWSHeader(com.nimbusds.jose.JWSAlgorithm.RS256),
                claims.build());
        jwt.sign(signer);
        return jwt.serialize();
      } catch (Exception e) {
        throw new IllegalStateException(e);
      }
    }
  }
}
