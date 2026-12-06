package com.kitchensync.recipe.application;

/**
 * Use-case-exception met HTTP-status en code (RFC-7807-mapping in adapter.in; patroon inventory
 * {@code CatalogApiException}). {@code code} is de machine-leesbare problem-detail-code
 * (lowercase-kebab, conventies §4.7).
 */
public class RecipeApiException extends RuntimeException {

  public enum Code {
    NOT_FOUND("not-found"),
    FORBIDDEN("forbidden"),
    NOT_ALLOWED("not-allowed");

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

  public RecipeApiException(String message, Code code, int status) {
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
