package com.blomict.elasticanalysis.ingest.kamer;

import java.net.URI;
import org.jspecify.annotations.Nullable;

/**
 * One entry of a SyncFeed page: a document entity as the Kamer currently describes it.
 *
 * @param id the document's GUID
 * @param deleted whether the Kamer has deleted the document ({@code tk:verwijderd})
 * @param mediaType the file's media type ({@code tk:contentType}), if any
 * @param enclosure where the file is, if any
 * @param title {@code titel}
 * @param subject {@code onderwerp}
 * @param kind {@code soort}
 * @param date {@code datum}
 * @param reference {@code documentNummer}
 */
public record FeedEntry(
    String id,
    boolean deleted,
    @Nullable String mediaType,
    @Nullable URI enclosure,
    @Nullable String title,
    @Nullable String subject,
    @Nullable String kind,
    @Nullable String date,
    @Nullable String reference) {}
