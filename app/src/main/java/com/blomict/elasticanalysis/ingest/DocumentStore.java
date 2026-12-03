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
   * Stores a document version unless the same bytes are already stored for it.
   *
   * @param source the source's name
   * @param document the collected document
   * @param collectedAt when it was collected
   * @return the stored version, or empty if these bytes were already stored for this document
   */
  @Transactional
  public Optional<StoredDocument> store(
      String source, CollectedDocument document, Instant collectedAt) {
    byte[] content = document.content();
    ContentHash hash = ContentHash.of(content);
    OffsetDateTime at = utc(collectedAt);
    jdbc.update(
        """
        INSERT INTO document_content (content_hash, bytes, stored_at) VALUES (?, ?, ?)
        ON CONFLICT (content_hash) DO NOTHING\
        """,
        hash.hex(),
        content,
        at);
    // A document the source withdrew and later published again with the same bytes comes back.
    List<UUID> ids =
        jdbc.query(
            """
            INSERT INTO document
                (id, source, source_id, source_url, content_hash, media_type, collected_at)
            VALUES (?, ?, ?, ?, ?, ?, ?)
            ON CONFLICT (source, source_id, content_hash) DO UPDATE SET withdrawn_at = NULL
                WHERE document.withdrawn_at IS NOT NULL
            RETURNING id\
            """,
            (row, rowNumber) -> row.getObject(1, UUID.class),
            UUID.randomUUID(),
            source,
            document.sourceId(),
            document.sourceUrl().toString(),
            hash.hex(),
            document.mediaType(),
            at);
    if (ids.isEmpty()) {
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
    return Optional.of(new StoredDocument(ids.getFirst(), hash, collectedAt, earlier));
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

  private static OffsetDateTime utc(Instant instant) {
    return instant.atOffset(ZoneOffset.UTC);
  }
}
