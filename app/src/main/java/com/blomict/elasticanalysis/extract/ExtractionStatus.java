package com.blomict.elasticanalysis.extract;

/** How an extraction ended. */
public enum ExtractionStatus {

  /** All text was extracted. */
  EXTRACTED,

  /** Text was extracted up to the character limit; the rest was left out. */
  TRUNCATED,

  /** The file was read but holds no text, such as a scan without a text layer. */
  EMPTY,

  /** The file could not be read. */
  FAILED,

  /** Reading the file took longer than the time limit; it is tried again when next seen. */
  TIMED_OUT;

  /**
   * Returns whether this outcome produced text worth indexing.
   *
   * @return true for {@link #EXTRACTED} and {@link #TRUNCATED}
   */
  public boolean hasText() {
    return this == EXTRACTED || this == TRUNCATED;
  }
}
