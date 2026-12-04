package com.blomict.elasticanalysis.search;

import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Shows the search log over HTTP; for overseers. */
@RestController
public class SearchLogController {

  private static final int MAX_LIMIT = 500;

  private final SearchLog log;

  /**
   * Creates the controller.
   *
   * @param log the search log
   */
  public SearchLogController(SearchLog log) {
    this.log = log;
  }

  /**
   * Lists the most recent searches, newest first.
   *
   * @param limit the most entries to list, between 1 and 500
   * @return the entries
   */
  @GetMapping("/api/audit/searches")
  public List<SearchLogEntry> recent(@RequestParam(name = "limit", defaultValue = "50") int limit) {
    return log.recent(Math.clamp(limit, 1, MAX_LIMIT));
  }
}
