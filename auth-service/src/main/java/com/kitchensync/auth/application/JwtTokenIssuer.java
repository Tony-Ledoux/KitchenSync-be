package com.kitchensync.auth.application;

import com.kitchensync.auth.domain.Membership;
import com.kitchensync.auth.domain.User;
import jakarta.annotation.PostConstruct;
import java.nio.charset.StandardCharsets;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.NoSuchAlgorithmException;
import java.security.interfaces.RSAPrivateKey;
import java.security.interfaces.RSAPublicKey;
import java.security.spec.PKCS8EncodedKeySpec;
import java.security.spec.X509EncodedKeySpec;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * JWT-issuer (RS256). Claims: sub (userId), email, role (globalRole), hh (householdId), hhRole
 * (OWNER/MEMBER). Sleutels uit config; bij ontbreken (dev) worden ze gegenereerd.
 *
 * <p>Access-TTL conform spec §4.1.1: 15 minuten ({@code auth.jwt.access-ttl}). Dit is de enige
 * token waar services mee authoriseren; het refresh-tweeluik komt in slice 2f'.
 */
@Component
@ConfigurationProperties(prefix = "auth.jwt")
public class JwtTokenIssuer {

  private static final String ALG = "RS256";

  private String privateKeyPem;
  private String publicKeyPem;
  private Duration accessTtl = Duration.ofMinutes(15);

  private RSAPrivateKey privateKey;
  private RSAPublicKey publicKey;

  /**
   * Sleutels laden gebeurt HIER, niet in de constructor: bij setter-binding van
   * {@code @ConfigurationProperties} is de constructor al gedraaid vóórdat de properties gebonden
   * zijn — een constructor-laad/geneareer-actie ziet dan een lege {@code privateKeyPem} en negeert
   * {@code JWT_PRIVATE_KEY_PEM} stilzwijgend (slice 3c-bug; gedekt door
   * JwtTokenIssuerKeyConfigTest).
   */
  @PostConstruct
  void initKeys() {
    KeyPair pair = null;
    if (privateKeyPem != null && !privateKeyPem.isBlank()) {
      pair = loadKeyPair();
    }
    if (pair == null) {
      pair = generateRsaKeyPair();
    }
    this.privateKey = (RSAPrivateKey) pair.getPrivate();
    this.publicKey = (RSAPublicKey) pair.getPublic();
  }

  public record Token(String value, Instant expiresAt) {}

  public Token issue(User user, Membership membership) {
    Instant now = Instant.now();
    Instant exp = now.plus(accessTtl);
    String header = base64Url("{\"alg\":\"" + ALG + "\",\"typ\":\"JWT\"}");
    String payload =
        base64Url(
            "{\"sub\":\""
                + user.id()
                + "\",\"email\":\""
                + user.email()
                + "\",\"role\":\""
                + user.globalRole().name()
                + "\",\"hh\":\""
                + membership.householdId()
                + "\",\"hhRole\":\""
                + membership.role().name()
                + "\",\"iat\":"
                + now.getEpochSecond()
                + ",\"exp\":"
                + exp.getEpochSecond()
                + "}");
    String signature = sign(header + "." + payload);
    return new Token(header + "." + payload + "." + signature, exp);
  }

  /**
   * Token voor een user zonder huishouden (verse registratie, admin/seed-admin): hh/hhRole-claims
   * ontbreken. Toereikbaar om een eerste huishouden aan te maken (POST /api/households) — de
   * bootstrap-flow (geen chicken-and-egg).
   */
  public Token issueWithoutHousehold(User user) {
    Instant now = Instant.now();
    Instant exp = now.plus(accessTtl);
    String header = base64Url("{\"alg\":\"" + ALG + "\",\"typ\":\"JWT\"}");
    String payload =
        base64Url(
            "{\"sub\":\""
                + user.id()
                + "\",\"email\":\""
                + user.email()
                + "\",\"role\":\""
                + user.globalRole().name()
                + "\",\"iat\":"
                + now.getEpochSecond()
                + ",\"exp\":"
                + exp.getEpochSecond()
                + "}");
    String signature = sign(header + "." + payload);
    return new Token(header + "." + payload + "." + signature, exp);
  }

  public RSAPublicKey publicKey() {
    return publicKey;
  }

  public void setPrivateKeyPem(String privateKeyPem) {
    this.privateKeyPem = privateKeyPem;
  }

  public void setPublicKeyPem(String publicKeyPem) {
    this.publicKeyPem = publicKeyPem;
  }

  public void setAccessTtl(Duration accessTtl) {
    this.accessTtl = accessTtl;
  }

  private String sign(String data) {
    try {
      java.security.Signature sig = java.security.Signature.getInstance("SHA256withRSA");
      sig.initSign(privateKey);
      sig.update(data.getBytes(StandardCharsets.UTF_8));
      return Base64.getUrlEncoder().withoutPadding().encodeToString(sig.sign());
    } catch (java.security.GeneralSecurityException e) {
      throw new IllegalStateException("Signing mislukt", e);
    }
  }

  private static String base64Url(String json) {
    return Base64.getUrlEncoder()
        .withoutPadding()
        .encodeToString(json.getBytes(StandardCharsets.UTF_8));
  }

  private static KeyPair generateRsaKeyPair() {
    try {
      KeyPairGenerator gen = KeyPairGenerator.getInstance("RSA");
      gen.initialize(2048);
      return gen.generateKeyPair();
    } catch (NoSuchAlgorithmException e) {
      throw new IllegalStateException("RSA niet beschikbaar", e);
    }
  }

  private KeyPair loadKeyPair() {
    try {
      byte[] privDer = Base64.getDecoder().decode(stripPem(privateKeyPem, "PRIVATE KEY"));
      byte[] pubDer = Base64.getDecoder().decode(stripPem(publicKeyPem, "PUBLIC KEY"));
      var priv =
          java.security.KeyFactory.getInstance("RSA")
              .generatePrivate(new PKCS8EncodedKeySpec(privDer));
      var pub =
          java.security.KeyFactory.getInstance("RSA")
              .generatePublic(new X509EncodedKeySpec(pubDer));
      return new KeyPair((RSAPublicKey) pub, (RSAPrivateKey) priv);
    } catch (Exception e) {
      throw new IllegalStateException("Ongeldige JWT-sleutels (PEM)", e);
    }
  }

  private static String stripPem(String pem, String label) {
    return pem.replace("-----BEGIN " + label + "-----", "")
        .replace("-----END " + label + "-----", "")
        .replaceAll("\\s", "");
  }
}
