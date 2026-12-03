package com.blomict.elasticanalysis.ingest;

import org.jspecify.annotations.Nullable;

/**
 * What the source says about a document, kept next to its bytes.
 *
 * @param title a display title; never blank
 * @param subject what the document is about, if the source says
 * @param kind the source's document type, such as "Brief regering"
 * @param date the document's own date as the source writes it
 * @param reference the source's document number, such as "2026D61317"
 */
public record Description(
    String title,
    @Nullable String subject,
    @Nullable String kind,
    @Nullable String date,
    @Nullable String reference) {}
