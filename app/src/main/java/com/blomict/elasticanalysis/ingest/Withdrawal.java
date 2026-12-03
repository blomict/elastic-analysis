package com.blomict.elasticanalysis.ingest;

/**
 * A document the source has withdrawn. Its originals stay as evidence; it leaves the index.
 *
 * @param sourceId the source's identifier for the document
 */
public record Withdrawal(String sourceId) implements Change {}
