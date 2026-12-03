package com.blomict.elasticanalysis.ingest;

/**
 * What one ingest run did.
 *
 * @param source the source's name
 * @param batches how many batches were fetched
 * @param stored how many documents or new versions were stored and indexed
 * @param unchanged how many documents were already stored with the same bytes
 * @param withdrawn how many stored documents the source withdrew
 * @param skipped how many entries were left out
 * @param caughtUp whether the source had nothing more
 */
public record IngestReport(
    String source,
    int batches,
    int stored,
    int unchanged,
    int withdrawn,
    int skipped,
    boolean caughtUp) {}
