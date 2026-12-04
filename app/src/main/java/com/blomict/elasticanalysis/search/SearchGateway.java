package com.blomict.elasticanalysis.search;

import com.blomict.elasticanalysis.cases.CaseService;
import com.blomict.elasticanalysis.cases.InvestigationCase;
import java.io.IOException;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Service;

/**
 * The only way to search the collected documents. A search must name a case: the case must exist,
 * be open, and have the searcher as a member. Every search is written to the search log before it
 * runs, with who asked, in which case and for what; a refused search is logged with the reason. An
 * architecture test fails the build if any other class calls the index's search.
 */
@Service
public class SearchGateway {

  private final DocumentIndex index;
  private final SearchLog log;
  private final CaseService cases;

  /**
   * Creates the gateway.
   *
   * @param index the search index
   * @param log the search log
   * @param cases the cases searches must belong to
   */
  public SearchGateway(DocumentIndex index, SearchLog log, CaseService cases) {
    this.index = index;
    this.log = log;
    this.cases = cases;
  }

  /**
   * Searches within a case, after logging who searches for what.
   *
   * @param searcher who is searching
   * @param caseId the case the search is for
   * @param words the words to search for
   * @param size the most hits to return
   * @return the best hits, best first
   * @throws CaseAccessDeniedException if the case does not allow this search; the refusal is logged
   * @throws IOException if Elasticsearch cannot be reached; the log keeps the unfinished entry
   */
  public List<SearchHit> search(Searcher searcher, UUID caseId, String words, int size)
      throws IOException {
    Instant now = Instant.now();
    InvestigationCase investigation = cases.find(caseId).orElse(null);
    String refusal = refusal(investigation, caseId, searcher, now);
    if (refusal != null) {
      log.refused(searcher, investigation == null ? null : caseId, words, refusal, now);
      throw new CaseAccessDeniedException();
    }
    long entry = log.started(searcher, caseId, words, now);
    List<SearchHit> hits = index.search(words, size);
    log.finished(entry, hits.size(), Instant.now());
    return hits;
  }

  /** Says why the case does not allow the search, or nothing if it does. */
  private static @Nullable String refusal(
      @Nullable InvestigationCase investigation, UUID caseId, Searcher searcher, Instant now) {
    if (investigation == null) {
      return "there is no case " + caseId;
    }
    if (!investigation.isOpenAt(now)) {
      return "case " + investigation.reference() + " is closed";
    }
    if (!investigation.hasMember(searcher.username())) {
      return searcher.username() + " is not a member of case " + investigation.reference();
    }
    return null;
  }
}
