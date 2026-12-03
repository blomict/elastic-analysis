package com.blomict.elasticanalysis.ingest;

import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

/** Keeps each source's resume position in PostgreSQL, so a restart continues where it stopped. */
@Repository
public class CursorStore {

  private final JdbcTemplate jdbc;

  /**
   * Creates the store.
   *
   * @param jdbc the connection to PostgreSQL
   */
  public CursorStore(JdbcTemplate jdbc) {
    this.jdbc = jdbc;
  }

  /**
   * Loads a source's cursor.
   *
   * @param source the source's name
   * @return the stored cursor, or empty if the source has never been collected
   */
  public Optional<String> load(String source) {
    List<String> positions =
        jdbc.query(
            "SELECT position FROM ingest_cursor WHERE source = ?",
            (row, rowNumber) -> row.getString(1),
            source);
    return positions.stream().findFirst();
  }

  /**
   * Saves a source's cursor, replacing the previous one.
   *
   * @param source the source's name
   * @param position the cursor
   * @param at when it was reached
   */
  public void save(String source, String position, Instant at) {
    jdbc.update(
        """
        INSERT INTO ingest_cursor (source, position, updated_at) VALUES (?, ?, ?)
        ON CONFLICT (source) DO UPDATE
            SET position = EXCLUDED.position, updated_at = EXCLUDED.updated_at\
        """,
        source,
        position,
        at.atOffset(ZoneOffset.UTC));
  }
}
