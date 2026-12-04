package com.blomict.elasticanalysis.search;

import java.io.IOException;
import java.util.List;
import java.util.UUID;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Searches the collected documents over HTTP; for analysts. */
@RestController
public class SearchController {

  private static final int MAX_SIZE = 100;

  private final SearchGateway gateway;

  /**
   * Creates the controller.
   *
   * @param gateway the logged way to search
   */
  public SearchController(SearchGateway gateway) {
    this.gateway = gateway;
  }

  /**
   * Searches the collected documents within a case.
   *
   * @param caseId the case the search is for; the caller must be a member and the case open
   * @param query the words to search for
   * @param size the most hits to return, between 1 and 100
   * @param authentication the caller's access token
   * @return the best hits, each with its provenance and the passages that match
   * @throws IOException if Elasticsearch cannot be reached
   */
  @GetMapping("/api/search")
  public List<SearchHit> search(
      @RequestParam("case") UUID caseId,
      @RequestParam("q") String query,
      @RequestParam(name = "size", defaultValue = "20") int size,
      JwtAuthenticationToken authentication)
      throws IOException {
    Searcher searcher =
        new Searcher(
            authentication.getName(),
            authentication.getToken().getClaimAsString("preferred_username"));
    return gateway.search(searcher, caseId, query, Math.clamp(size, 1, MAX_SIZE));
  }
}
