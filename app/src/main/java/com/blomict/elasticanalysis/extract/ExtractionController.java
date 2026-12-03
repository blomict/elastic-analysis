package com.blomict.elasticanalysis.extract;

import java.io.IOException;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Starts a text backfill over HTTP. */
@RestController
public class ExtractionController {

  private static final int MAX_LIMIT = 200;

  private final ExtractionService service;

  /**
   * Creates the controller.
   *
   * @param service does the extraction
   */
  public ExtractionController(ExtractionService service) {
    this.service = service;
  }

  /**
   * Reads stored originals that have no text yet.
   *
   * @param limit the most originals to read, between 1 and 200
   * @return what the run did
   * @throws IOException if Elasticsearch cannot be reached
   * @throws InterruptedException if the thread is interrupted while waiting
   */
  @PostMapping("/api/extract/backfill")
  public BackfillReport backfill(@RequestParam(name = "limit", defaultValue = "20") int limit)
      throws IOException, InterruptedException {
    return service.backfill(Math.clamp(limit, 1, MAX_LIMIT));
  }
}
