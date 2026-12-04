package com.blomict.elasticanalysis.cases;

/**
 * A case request that conflicts with the cases that exist: a reference in use, or a closed case.
 */
public final class CaseConflictException extends RuntimeException {

  private static final long serialVersionUID = 1L;

  private final String reason;

  /**
   * Creates the exception.
   *
   * @param reason what conflicts, safe to show to the caller
   */
  public CaseConflictException(String reason) {
    super(reason);
    this.reason = reason;
  }

  /**
   * Returns what conflicts.
   *
   * @return the reason, safe to show to the caller
   */
  public String reason() {
    return reason;
  }
}
