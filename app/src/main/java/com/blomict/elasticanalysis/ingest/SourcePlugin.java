package com.blomict.elasticanalysis.ingest;

import java.io.IOException;

/**
 * A public source the platform collects from. Each plug-in turns its source's own paging into
 * batches and an opaque cursor; the platform stores the cursor and resumes from it.
 */
public interface SourcePlugin {

  /**
   * Returns the source's name, used in URLs, in the database and in the index.
   *
   * @return a short lowercase name, such as {@code tweedekamer}
   */
  String name();

  /**
   * Returns where collection starts when the source has no stored cursor yet.
   *
   * @return the first cursor
   */
  String startCursor();

  /**
   * Fetches the batch that starts at the cursor.
   *
   * @param cursor a cursor from {@link #startCursor()} or from an earlier batch
   * @return the batch, with the cursor of the next one
   * @throws IOException if the source cannot be read
   * @throws InterruptedException if the thread is interrupted while waiting
   */
  Batch fetch(String cursor) throws IOException, InterruptedException;
}
