package com.blomict.elasticanalysis.cases;

import java.sql.Array;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

/**
 * Keeps cases in PostgreSQL. The database refuses to change a case except to close it once, and
 * refuses any change to its members.
 */
@Repository
public class CaseStore {

  private static final String SELECT =
      """
      SELECT c.id, c.reference, c.title, c.purpose, c.opened_by, c.opened_at, c.closes_at,
             c.closed_by, c.closed_at,
             ARRAY(SELECT m.username FROM case_member m WHERE m.case_id = c.id
                   ORDER BY m.username) AS members
      FROM investigation_case c
      """;

  private final JdbcTemplate jdbc;

  /**
   * Creates the store.
   *
   * @param jdbc the connection to PostgreSQL
   */
  public CaseStore(JdbcTemplate jdbc) {
    this.jdbc = jdbc;
  }

  /**
   * Stores a new case with its members.
   *
   * @param id the case's identifier
   * @param draft the checked request
   * @param openedBy who opens it
   * @param openedAt when
   * @throws org.springframework.dao.DuplicateKeyException if the reference is in use
   */
  @Transactional
  public void insert(UUID id, NewCase.Draft draft, String openedBy, Instant openedAt) {
    jdbc.update(
        """
        INSERT INTO investigation_case
            (id, reference, title, purpose, opened_by, opened_at, closes_at)
        VALUES (?, ?, ?, ?, ?, ?, ?)\
        """,
        id,
        draft.reference(),
        draft.title(),
        draft.purpose(),
        openedBy,
        utc(openedAt),
        utc(openedAt).plusDays(draft.durationDays()));
    for (String member : draft.members()) {
      jdbc.update("INSERT INTO case_member (case_id, username) VALUES (?, ?)", id, member);
    }
  }

  /**
   * Finds a case.
   *
   * @param id the case's identifier
   * @return the case, or empty if there is none with this identifier
   */
  public Optional<InvestigationCase> find(UUID id) {
    return jdbc.query(SELECT + "WHERE c.id = ?", CaseStore::read, id).stream().findFirst();
  }

  /**
   * Lists every case, newest first.
   *
   * @return the cases
   */
  public List<InvestigationCase> all() {
    return jdbc.query(SELECT + "ORDER BY c.opened_at DESC, c.reference", CaseStore::read);
  }

  /**
   * Closes a case that is not closed yet.
   *
   * @param id the case's identifier
   * @param closedBy who closes it
   * @param closedAt when
   * @return whether a case was closed; false if there is none open with this identifier
   */
  public boolean close(UUID id, String closedBy, Instant closedAt) {
    return jdbc.update(
            """
            UPDATE investigation_case SET closed_by = ?, closed_at = ?
            WHERE id = ? AND closed_at IS NULL\
            """,
            closedBy,
            utc(closedAt),
            id)
        == 1;
  }

  private static InvestigationCase read(ResultSet row, int rowNumber) throws SQLException {
    Array members = row.getArray("members");
    return new InvestigationCase(
        row.getObject("id", UUID.class),
        row.getString("reference"),
        row.getString("title"),
        row.getString("purpose"),
        Arrays.asList((String[]) members.getArray()),
        row.getString("opened_by"),
        row.getObject("opened_at", OffsetDateTime.class),
        row.getObject("closes_at", OffsetDateTime.class),
        row.getString("closed_by"),
        row.getObject("closed_at", OffsetDateTime.class));
  }

  private static OffsetDateTime utc(Instant instant) {
    return instant.atOffset(ZoneOffset.UTC);
  }
}
