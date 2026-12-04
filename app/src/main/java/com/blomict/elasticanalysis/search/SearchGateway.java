package com.blomict.elasticanalysis.search;

import java.io.IOException;
import java.time.Instant;
import java.util.List;
import org.springframework.stereotype.Service;

/**
 * The only way to search the collected documents. Every search is written to the search log before
 * it runs, with who asked and what; an architecture test fails the build if any other class calls
 * the index's search.
 */
@Service
public class SearchGateway {

  private final DocumentIndex index;
  private final SearchLog log;

  /**
   * Creates the gateway.
   *
   * @param index the search index
   * @param log the search log
   */
  public SearchGateway(DocumentIndex index, SearchLog log) {
    this.index = index;
    this.log = log;
  }

  /**
   * Searches, after logging who searches for what.
   *
   * @param searcher who is searching
   * @param words the words to search for
   * @param size the most hits to return
   * @return the best hits, best first
   * @throws IOException if Elasticsearch cannot be reached; the log keeps the unfinished entry
   */
  public List<SearchHit> search(Searcher searcher, String words, int size) throws IOException {
    long entry = log.started(searcher, words, Instant.now());
    List<SearchHit> hits = index.search(words, size);
    log.finished(entry, hits.size(), Instant.now());
    return hits;
  }
}
