package com.blomict.elasticanalysis.ingest;

import java.io.IOException;
import java.net.URI;

/** A response body longer than the caller allowed; reading stopped at the limit. */
public final class ResponseTooLargeException extends IOException {

  private static final long serialVersionUID = 1L;

  /**
   * Creates the exception.
   *
   * @param uri the requested URI
   * @param maxBytes the limit that was exceeded
   */
  public ResponseTooLargeException(URI uri, int maxBytes) {
    super("GET " + uri + " returned more than " + maxBytes + " bytes");
  }
}
