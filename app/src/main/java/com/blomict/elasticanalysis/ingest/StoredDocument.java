package com.blomict.elasticanalysis.ingest;

import com.blomict.elasticanalysis.provenance.ContentHash;
import java.time.Instant;
import java.util.UUID;

/**
 * A document version that was just stored.
 *
 * @param id the row's identifier
 * @param contentHash the SHA-256 of the original bytes
 * @param collectedAt when it was collected
 * @param replacesEarlierVersion whether the source's earlier bytes for this document are stored too
 */
public record StoredDocument(
    UUID id, ContentHash contentHash, Instant collectedAt, boolean replacesEarlierVersion) {}
