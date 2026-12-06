package com.kitchensync.menu.application;

/** Fouten van de menu-API (RFC-7807-mapping in de advice; patroon recipe/inventory). */
public class MenuApiException extends RuntimeException {

  public enum Code {
    NOT_FOUND("not-found"),
    UNPROCESSABLE("not-allowed"),
    BAD_REQUEST("bad-request"),
    FORBIDDEN("forbidden");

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

  public MenuApiException(String message, Code code, int status) {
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
