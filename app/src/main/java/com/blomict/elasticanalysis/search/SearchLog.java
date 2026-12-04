package com.blomict.elasticanalysis.search;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

/**
 * The record of every search, in PostgreSQL. An entry is written before the search runs and
 * completed when it returns, so a search that fails still leaves its trace; a refused search is
 * written with the reason. The database refuses to delete entries or to change them once completed
 * or refused.
 */
@Repository
public class SearchLog {

  private final JdbcTemplate jdbc;

  /**
   * Creates the log.
   *
   * @param jdbc the connection to PostgreSQL
   */
  public SearchLog(JdbcTemplate jdbc) {
    this.jdbc = jdbc;
  }

  /**
   * Records that a search is starting.
   *
   * @param searcher who is searching
   * @param caseId the case it is for
   * @param query the words searched for
   * @param at when
   * @return the entry's number, to complete it with
   */
  public long started(Searcher searcher, UUID caseId, String query, Instant at) {
    return jdbc.query(
            """
            INSERT INTO search_log (searched_at, subject, username, case_id, query)
            VALUES (?, ?, ?, ?, ?)
            RETURNING id\
            """,
            (row, rowNumber) -> row.getLong(1),
            utc(at),
            searcher.subject(),
            searcher.username(),
            caseId,
            query)
        .getFirst();
  }

  /**
   * Records that a search was refused.
   *
   * @param searcher who tried to search
   * @param caseId the case named, if it exists
   * @param query the words they tried to search for
   * @param refusal why it was refused
   * @param at when
   */
  public void refused(
      Searcher searcher, @Nullable UUID caseId, String query, String refusal, Instant at) {
    jdbc.update(
        """
        INSERT INTO search_log (searched_at, subject, username, case_id, query, refusal)
        VALUES (?, ?, ?, ?, ?, ?)\
        """,
        utc(at),
        searcher.subject(),
        searcher.username(),
        caseId,
        query,
        refusal);
  }

  /**
   * Records that a search returned.
   *
   * @param id the entry's number from {@link #started}
   * @param resultCount how many hits were returned
   * @param at when
   */
  public void finished(long id, int resultCount, Instant at) {
    jdbc.update(
        "UPDATE search_log SET result_count = ?, finished_at = ? WHERE id = ?",
        resultCount,
        utc(at),
        id);
  }

  /**
   * Lists the most recent searches, newest first.
   *
   * @param limit the most entries to list
   * @return the entries
   */
  public List<SearchLogEntry> recent(int limit) {
    return jdbc.query(
        """
        SELECT id, searched_at, subject, username, case_id, query, result_count, finished_at,
               refusal
        FROM search_log ORDER BY id DESC LIMIT ?\
        """,
        (row, rowNumber) ->
            new SearchLogEntry(
                row.getLong("id"),
                row.getObject("searched_at", OffsetDateTime.class),
                row.getString("subject"),
                row.getString("username"),
                row.getObject("case_id", UUID.class),
                row.getString("query"),
                row.getObject("result_count", Integer.class),
                row.getObject("finished_at", OffsetDateTime.class),
                row.getString("refusal")),
        limit);
  }

  private static OffsetDateTime utc(Instant instant) {
    return instant.atOffset(ZoneOffset.UTC);
  }
}
