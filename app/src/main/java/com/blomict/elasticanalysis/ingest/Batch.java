package com.blomict.elasticanalysis.ingest;

import java.util.List;

/**
 * One batch of changes from a source, in the order the source reported them.
 *
 * @param changes the documents collected and withdrawn, in source order
 * @param skipped how many entries were left out, such as files over the size limit
 * @param nextCursor where the next batch starts
 * @param caughtUp whether the source had nothing after this batch
 */
public record Batch(List<Change> changes, int skipped, String nextCursor, boolean caughtUp) {

  /** Copies the list, so the batch cannot change afterwards. */
  public Batch {
    changes = List.copyOf(changes);
  }
}
