package com.blomict.elasticanalysis.ingest.kamer;

import java.io.IOException;

/** A SyncFeed page that cannot be read as the Tweede Kamer documents it. */
public final class FeedFormatException extends IOException {

  private static final long serialVersionUID = 1L;

  /**
   * Creates the exception.
   *
   * @param message what is wrong
   */
  public FeedFormatException(String message) {
    super(message);
  }

  /**
   * Creates the exception.
   *
   * @param message what is wrong
   * @param cause the parser's error
   */
  public FeedFormatException(String message, Throwable cause) {
    super(message, cause);
  }
}
