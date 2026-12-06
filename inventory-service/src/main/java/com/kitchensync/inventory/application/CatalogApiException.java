package com.kitchensync.inventory.application;

/**
 * Use-case-exception met HTTP-status en code (RFC-7807-mapping in adapter.in; patroon auth-service
 * AuthUseCases.ApiException). {@code code} is de machine-leesbare problem-detail-code
 * (lowercase-kebab, conventions uit §4.7).
 */
public class CatalogApiException extends RuntimeException {

  public enum Code {
    DUPLICATE_EAN("duplicate-ean"),
    ALREADY_FORKEDED("already-forked"),
    NOT_FOUND("not-found"),
    FORBIDDEN("forbidden"),
    NOT_ALLOWED("not-allowed"),
    // JWT-trust-retrofit (fase 5-slice 0): X-Household-Id-problemen op /api-endpoints — de
    // gateway valideert header↔token, maar de service blijft fail-closed op een ontbrekende/
    // kapotte header (400, eigen code i.p.v. de oude household-context-required/invalid).
    HOUSEHOLD_REQUIRED("household-context-required"),
    HOUSEHOLD_INVALID("household-context-invalid");

    private final String wire;

    Code(String wire) {
      this.wire = wire;
    }

    public String wire() {
      return wire;
    }
  }

  private final Code code;
  private final int status;

  public CatalogApiException(String message, Code code, int status) {
    super(message);
    this.code = code;
    this.status = status;
  }

  public Code code() {
    return code;
  }

  public int status() {
    return status;
  }
}
