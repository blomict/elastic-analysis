package com.blomict.elasticanalysis.cases;

/** A request to open a case that is incomplete or out of bounds. */
public final class InvalidCaseException extends RuntimeException {

  private static final long serialVersionUID = 1L;

  private final String reason;

  /**
   * Creates the exception.
   *
   * @param reason what is wrong, safe to show to the caller
   */
  public InvalidCaseException(String reason) {
    super(reason);
    this.reason = reason;
  }

  /**
   * Returns what is wrong.
   *
   * @return the reason, safe to show to the caller
   */
  public String reason() {
    return reason;
  }
}
