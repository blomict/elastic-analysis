package com.blomict.elasticanalysis.ingest;

import com.blomict.elasticanalysis.provenance.ContentHash;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

/**
 * Keeps every original in PostgreSQL with its provenance: the source, its identifier, the URL it
 * came from, the SHA-256 of its bytes and when it was collected. Bytes are stored once per hash.
 * Nothing is updated in place except the moment a source withdraws a document.
 */
@Repository
public class DocumentStore {

  private final JdbcTemplate jdbc;

  /**
   * Creates the store.
   *
   * @param jdbc the connection to PostgreSQL
   */
  public DocumentStore(JdbcTemplate jdbc) {
    this.jdbc = jdbc;
  }

  /**
   * Stores a document version unless the same bytes are already stored and indexed for it.
   *
   * <p>A version that was stored but never indexed, because the run stopped in between, is returned
   * again so that it gets indexed now. So is a version the source withdrew and later published
   * again.
   *
   * @param source the source's name
   * @param document the collected document
   * @param collectedAt when it was collected
   * @return the version to index, or empty if these bytes are already stored and indexed
   */
  @Transactional
  public Optional<StoredDocument> store(
      String source, CollectedDocument document, Instant collectedAt) {
    byte[] content = document.content();
    ContentHash hash = ContentHash.of(content);
    jdbc.update(
        """
        INSERT INTO document_content (content_hash, bytes, stored_at) VALUES (?, ?, ?)
        ON CONFLICT (content_hash) DO NOTHING\
        """,
        hash.hex(),
        content,
        utc(collectedAt));
    List<Row> rows =
        jdbc.query(
            """
            INSERT INTO document
                (id, source, source_id, source_url, content_hash, media_type, collected_at)
            VALUES (?, ?, ?, ?, ?, ?, ?)
            ON CONFLICT (source, source_id, content_hash) DO UPDATE SET withdrawn_at = NULL
                WHERE document.withdrawn_at IS NOT NULL OR document.indexed_at IS NULL
            RETURNING id, collected_at\
            """,
            (row, rowNumber) ->
                new Row(
                    row.getObject("id", UUID.class),
                    row.getObject("collected_at", OffsetDateTime.class).toInstant()),
            UUID.randomUUID(),
            source,
            document.sourceId(),
            document.sourceUrl().toString(),
            hash.hex(),
            document.mediaType(),
            utc(collectedAt));
    if (rows.isEmpty()) {
      return Optional.empty();
    }
    boolean earlier =
        !jdbc.query(
                """
                SELECT 1 FROM document
                WHERE source = ? AND source_id = ? AND content_hash <> ?
                LIMIT 1\
                """,
                (row, rowNumber) -> row.getInt(1),
                source,
                document.sourceId(),
                hash.hex())
            .isEmpty();
    Row stored = rows.getFirst();
    return Optional.of(new StoredDocument(stored.id(), hash, stored.collectedAt(), earlier));
  }

  /**
   * Records that a stored version is in the index, so that a later run with the same bytes skips
   * it.
   *
   * @param id the stored version's identifier
   * @param at when it was indexed
   */
  public void markIndexed(UUID id, Instant at) {
    jdbc.update("UPDATE document SET indexed_at = ? WHERE id = ?", utc(at), id);
  }

  /**
   * Records that the source withdrew a document. The originals stay as evidence.
   *
   * @param source the source's name
   * @param sourceId the source's identifier for the document
   * @param at when the withdrawal was seen
   * @return how many stored versions were marked withdrawn; 0 if none was stored or all were
   */
  @Transactional
  public int withdraw(String source, String sourceId, Instant at) {
    return jdbc.update(
        """
        UPDATE document SET withdrawn_at = ?
        WHERE source = ? AND source_id = ? AND withdrawn_at IS NULL\
        """,
        utc(at),
        source,
        sourceId);
  }

  /** The columns {@link #store} reads back from an inserted or re-offered row. */
  private record Row(UUID id, Instant collectedAt) {}

  private static OffsetDateTime utc(Instant instant) {
    return instant.atOffset(ZoneOffset.UTC);
  }
}
