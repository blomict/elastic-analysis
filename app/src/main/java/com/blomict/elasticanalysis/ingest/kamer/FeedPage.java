package com.blomict.elasticanalysis.ingest.kamer;

import java.net.URI;
import java.util.List;
import org.jspecify.annotations.Nullable;

/**
 * One page of the SyncFeed.
 *
 * @param entries the entries, in feed order
 * @param next the next page, if the feed has more now
 * @param resume where to resume later once caught up
 */
public record FeedPage(List<FeedEntry> entries, @Nullable URI next, @Nullable URI resume) {

  /** Copies the list, so the page cannot change afterwards. */
  public FeedPage {
    entries = List.copyOf(entries);
  }
}
