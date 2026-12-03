package com.blomict.elasticanalysis.extract;

import com.blomict.elasticanalysis.provenance.ContentHash;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

/**
 * Keeps extracted text in PostgreSQL, keyed by the SHA-256 of the original it came from, with the
 * SHA-256 of the text itself and the extractor that produced it. Text is derived, so the same bytes
 * are read once however many documents share them.
 *
 * <p>A {@link ExtractionStatus#TIMED_OUT timed-out} extraction counts as not done: the file may
 * have been slow only because the machine was busy, so it is read again when next seen, and the new
 * result replaces the old one. Every other outcome is final.
 */
@Repository
public class TextStore {

  private final JdbcTemplate jdbc;

  /**
   * Creates the store.
   *
   * @param jdbc the connection to PostgreSQL
   */
  public TextStore(JdbcTemplate jdbc) {
    this.jdbc = jdbc;
  }

  /**
   * Finds the final extraction of an original.
   *
   * @param hash the original's hash
   * @return the extraction, or empty if the original has not been read yet or its reading timed out
   */
  public Optional<Extraction> find(ContentHash hash) {
    List<Extraction> found =
        jdbc.query(
            """
            SELECT status, text, extractor, problem FROM document_text
            WHERE content_hash = ? AND status <> 'TIMED_OUT'\
            """,
            (row, rowNumber) ->
                new Extraction(
                    ExtractionStatus.valueOf(row.getString("status")),
                    row.getString("text"),
                    row.getString("extractor"),
                    row.getString("problem")),
            hash.hex());
    return found.stream().findFirst();
  }

  /**
   * Stores an extraction, unless a final one is already stored for the original. It replaces a
   * timed-out one.
   *
   * @param hash the original's hash
   * @param extraction the extraction
   * @param at when it was made
   */
  public void save(ContentHash hash, Extraction extraction, Instant at) {
    String text = extraction.text();
    jdbc.update(
        """
        INSERT INTO document_text
            (content_hash, status, text, text_hash, extractor, problem, extracted_at)
        VALUES (?, ?, ?, ?, ?, ?, ?)
        ON CONFLICT (content_hash) DO UPDATE SET
            status = EXCLUDED.status,
            text = EXCLUDED.text,
            text_hash = EXCLUDED.text_hash,
            extractor = EXCLUDED.extractor,
            problem = EXCLUDED.problem,
            extracted_at = EXCLUDED.extracted_at
        WHERE document_text.status = 'TIMED_OUT'\
        """,
        hash.hex(),
        extraction.status().name(),
        text,
        ContentHash.of(text.getBytes(StandardCharsets.UTF_8)).hex(),
        extraction.extractor(),
        extraction.problem(),
        at.atOffset(ZoneOffset.UTC));
  }

  /**
   * Lists originals that have not been read yet, or whose reading timed out, oldest first.
   *
   * @param limit the most to list
   * @return their hashes
   */
  public List<ContentHash> pending(int limit) {
    return jdbc.query(
        """
        SELECT c.content_hash FROM document_content c
        WHERE NOT EXISTS (
            SELECT 1 FROM document_text t
            WHERE t.content_hash = c.content_hash AND t.status <> 'TIMED_OUT')
        ORDER BY c.stored_at, c.content_hash
        LIMIT ?\
        """,
        (row, rowNumber) -> ContentHash.parse(row.getString(1)),
        limit);
  }

  /**
   * Loads the bytes of a stored original.
   *
   * @param hash the original's hash, from {@link #pending(int)}
   * @return its bytes
   * @throws java.util.NoSuchElementException if no original has this hash
   */
  public byte[] content(ContentHash hash) {
    return jdbc.query(
            "SELECT bytes FROM document_content WHERE content_hash = ?",
            (row, rowNumber) -> row.getBytes(1),
            hash.hex())
        .getFirst();
  }

  /**
   * Returns the media type its source declared for a stored original.
   *
   * @param hash the original's hash, from {@link #pending(int)}
   * @return the media type of the first document collected with these bytes
   * @throws java.util.NoSuchElementException if no document has these bytes
   */
  public String mediaType(ContentHash hash) {
    return jdbc.query(
            """
            SELECT media_type FROM document WHERE content_hash = ?
            ORDER BY collected_at LIMIT 1\
            """,
            (row, rowNumber) -> row.getString(1),
            hash.hex())
        .getFirst();
  }
}
