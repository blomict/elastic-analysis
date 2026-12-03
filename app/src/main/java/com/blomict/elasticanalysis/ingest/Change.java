package com.blomict.elasticanalysis.ingest;

/** One change a source reports: a document collected, or a document withdrawn at the source. */
public sealed interface Change permits CollectedDocument, Withdrawal {

  /**
   * Returns the source's own identifier for the document.
   *
   * @return the identifier, stable across versions of the document
   */
  String sourceId();
}
