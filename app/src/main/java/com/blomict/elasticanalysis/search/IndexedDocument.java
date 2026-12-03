package com.blomict.elasticanalysis.search;

import org.jspecify.annotations.Nullable;

/**
 * A document as it is indexed and returned by search. Every hit carries its provenance: the stored
 * row, the source URL and the SHA-256 of the original bytes.
 *
 * @param documentId the stored row's identifier
 * @param source the source's name
 * @param sourceId the source's identifier for the document
 * @param sourceUrl where the original was downloaded from
 * @param contentHash the SHA-256 of the original bytes, in hex
 * @param mediaType the original's media type
 * @param collectedAt when it was collected, in ISO-8601
 * @param title a display title
 * @param subject what the document is about
 * @param kind the source's document type
 * @param date the document's own date
 * @param reference the source's document number
 * @param text the text extracted from the original, if it has any; search results leave it out
 */
public record IndexedDocument(
    String documentId,
    String source,
    String sourceId,
    String sourceUrl,
    String contentHash,
    String mediaType,
    String collectedAt,
    String title,
    @Nullable String subject,
    @Nullable String kind,
    @Nullable String date,
    @Nullable String reference,
    @Nullable String text) {}
