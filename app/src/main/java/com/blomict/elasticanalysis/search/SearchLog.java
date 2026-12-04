package com.blomict.elasticanalysis.search;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

/**
 * The record of every search, in PostgreSQL. An entry is written before the search runs and
 * completed when it returns, so a search that fails still leaves its trace. The database refuses to
 * delete entries or to change them once completed.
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
   * @param query the words searched for
   * @param at when
   * @return the entry's number, to complete it with
   */
  public long started(Searcher searcher, String query, Instant at) {
    return jdbc.query(
            """
            INSERT INTO search_log (searched_at, subject, username, query)
            VALUES (?, ?, ?, ?)
            RETURNING id\
            """,
            (row, rowNumber) -> row.getLong(1),
            utc(at),
            searcher.subject(),
            searcher.username(),
            query)
        .getFirst();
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
        SELECT id, searched_at, subject, username, query, result_count, finished_at
        FROM search_log ORDER BY id DESC LIMIT ?\
        """,
        (row, rowNumber) ->
            new SearchLogEntry(
                row.getLong("id"),
                row.getObject("searched_at", OffsetDateTime.class),
                row.getString("subject"),
                row.getString("username"),
                row.getString("query"),
                row.getObject("result_count", Integer.class),
                row.getObject("finished_at", OffsetDateTime.class)),
        limit);
  }

  private static OffsetDateTime utc(Instant instant) {
    return instant.atOffset(ZoneOffset.UTC);
  }
}
