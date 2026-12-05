package com.kitchensync.auth.application;

import static org.assertj.core.api.Assertions.assertThat;

import com.kitchensync.auth.domain.GlobalRole;
import com.kitchensync.auth.domain.Household;
import com.kitchensync.auth.domain.MemberRole;
import com.kitchensync.auth.domain.Membership;
import com.kitchensync.auth.domain.User;
import java.security.Key;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.NoSuchAlgorithmException;
import java.security.interfaces.RSAPublicKey;
import java.util.Base64;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.oauth2.jose.jws.SignatureAlgorithm;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;

/**
 * Slice 3c — de sleutels van auth-service móétén uit config komen (env {@code JWT_PRIVATE_KEY_PEM}
 * / {@code JWT_PUBLIC_KEY_PEM}, gedeeld met downstream services zoals inventory). Bewaakt de
 * binding-volgorde: bij setter-binding van {@code @ConfigurationProperties} draait de constructor
 * vóórdat de properties gebonden zijn — een constructor die de keypair laad/de geneareert ziet dus
 * een lege {@code privateKeyPem} en negeert de config stilzwijgend.
 *
 * <p>Rood vóór de {@code @PostConstruct}-fix in {@link JwtTokenIssuer}: de issuer dan met een
 * ephemeral keypair terwijl de config-sleutels gebonden zijn.
 */
@SpringBootTest
class JwtTokenIssuerKeyConfigTest {

  @SuppressWarnings("resource")
  static final PostgreSQLContainer<?> POSTGRES =
      new PostgreSQLContainer<>(DockerImageName.parse("postgres:18"));

  static {
    POSTGRES.start();
  }

  static final KeyPair KEYS = generateKeyPair();
  static final String PRIVATE_PEM = toPem(KEYS.getPrivate(), "PRIVATE KEY");
  static final String PUBLIC_PEM = toPem(KEYS.getPublic(), "PUBLIC KEY");

  @DynamicPropertySource
  static void properties(DynamicPropertyRegistry registry) {
    registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
    registry.add("spring.datasource.username", POSTGRES::getUsername);
    registry.add("spring.datasource.password", POSTGRES::getPassword);
    registry.add("auth.jwt.private-key-pem", () -> PRIVATE_PEM);
    registry.add("auth.jwt.public-key-pem", () -> PUBLIC_PEM);
  }

  @Autowired private JwtTokenIssuer issuer;

  @Test
  void issuerExposesConfiguredPublicKey() {
    assertThat(issuer.publicKey()).isEqualTo(KEYS.getPublic());
  }

  @Test
  void issuedTokenVerifiesWithConfiguredPublicKey() {
    User user =
        new User(
            UUID.randomUUID(),
            "keycfg-" + UUID.randomUUID() + "@t.be",
            "hash",
            "Key Cfg",
            GlobalRole.USER);
    Household household = new Household(UUID.randomUUID(), "Key Cfg HH", user.id());
    Membership membership =
        new Membership(UUID.randomUUID(), user.id(), household.id(), MemberRole.OWNER);

    JwtTokenIssuer.Token token = issuer.issue(user, membership);

    JwtDecoder decoder =
        NimbusJwtDecoder.withPublicKey((RSAPublicKey) KEYS.getPublic())
            .signatureAlgorithm(SignatureAlgorithm.RS256)
            .build();
    assertThat(decoder.decode(token.value()).getSubject()).isEqualTo(user.id().toString());
  }

  private static KeyPair generateKeyPair() {
    try {
      KeyPairGenerator gen = KeyPairGenerator.getInstance("RSA");
      gen.initialize(2048);
      return gen.generateKeyPair();
    } catch (NoSuchAlgorithmException e) {
      throw new IllegalStateException(e);
    }
  }

  private static String toPem(Key key, String label) {
    String body = Base64.getMimeEncoder(64, "\n".getBytes()).encodeToString(key.getEncoded());
    return "-----BEGIN " + label + "-----\n" + body + "\n-----END " + label + "-----\n";
  }
}
