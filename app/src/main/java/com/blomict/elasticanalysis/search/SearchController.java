package com.blomict.elasticanalysis.search;

import java.io.IOException;
import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Searches the collected documents over HTTP. */
@RestController
public class SearchController {

  private static final int MAX_SIZE = 100;

  private final DocumentIndex index;

  /**
   * Creates the controller.
   *
   * @param index the search index
   */
  public SearchController(DocumentIndex index) {
    this.index = index;
  }

  /**
   * Searches the collected documents.
   *
   * @param query the words to search for
   * @param size the most hits to return, between 1 and 100
   * @return the best hits, each with its provenance and the passages that match
   * @throws IOException if Elasticsearch cannot be reached
   */
  @GetMapping("/api/search")
  public List<SearchHit> search(
      @RequestParam("q") String query, @RequestParam(name = "size", defaultValue = "20") int size)
      throws IOException {
    return index.search(query, Math.clamp(size, 1, MAX_SIZE));
  }
}
