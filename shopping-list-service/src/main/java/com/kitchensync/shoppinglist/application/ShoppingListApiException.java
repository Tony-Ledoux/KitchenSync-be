package com.kitchensync.shoppinglist.application;

/** Fouten van de shopping-list-API (RFC-7807-mapping in de advice; patroon recipe/menu). */
public class ShoppingListApiException extends RuntimeException {

  public enum Code {
    NOT_FOUND("not-found"),
    UNPROCESSABLE("not-allowed"),
    BAD_REQUEST("bad-request"),
    FORBIDDEN("forbidden"),
    NO_MENU("no-menu-for-week");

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

  public ShoppingListApiException(String message, Code code, int status) {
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
