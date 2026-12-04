package com.blomict.elasticanalysis.security;

/**
 * The realm roles the application knows. Each person gets the one their work needs; no role can do
 * what another does, so an analyst cannot read the search log and an overseer cannot search.
 */
public final class Roles {

  /** Searches the collected documents. */
  public static final String ANALYST = "analyst";

  /** Runs collection and text extraction. */
  public static final String OPERATOR = "operator";

  /** Reads the search log, to check how searching is used. */
  public static final String OVERSEER = "overseer";

  private Roles() {}
}
