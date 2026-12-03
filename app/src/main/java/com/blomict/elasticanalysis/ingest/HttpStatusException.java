package com.blomict.elasticanalysis.ingest;

import java.io.IOException;
import java.net.URI;

/** A request answered with a status other than 200 OK, after any retries. */
public final class HttpStatusException extends IOException {

  private static final long serialVersionUID = 1L;

  private final int status;

  /**
   * Creates the exception.
   *
   * @param uri the requested URI
   * @param status the HTTP status of the last answer
   */
  public HttpStatusException(URI uri, int status) {
    super("GET " + uri + " answered " + status);
    this.status = status;
  }

  /**
   * Returns the HTTP status of the last answer.
   *
   * @return the status code
   */
  public int status() {
    return status;
  }
}
