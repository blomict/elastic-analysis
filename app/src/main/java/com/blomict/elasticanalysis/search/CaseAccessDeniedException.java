package com.blomict.elasticanalysis.search;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

/**
 * A search refused because the case does not allow it. The caller learns only that it was refused;
 * the reason goes to the search log, for the overseer.
 */
@ResponseStatus(value = HttpStatus.FORBIDDEN, reason = "not allowed to search in this case")
public final class CaseAccessDeniedException extends RuntimeException {

  private static final long serialVersionUID = 1L;

  /** Creates the exception; it carries no detail, so none can reach the caller. */
  public CaseAccessDeniedException() {
    super("not allowed to search in this case");
  }
}
