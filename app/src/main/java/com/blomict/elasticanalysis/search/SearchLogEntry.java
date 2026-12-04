package com.blomict.elasticanalysis.search;

import java.time.OffsetDateTime;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/**
 * One search, as the search log records it.
 *
 * @param id the entry's number; entries are numbered in the order searches started
 * @param searchedAt when the search started
 * @param subject who searched: their stable identifier at the identity provider
 * @param username who searched: their username, if known
 * @param caseId the case the search was for; empty if the case named does not exist
 * @param query the words searched for
 * @param resultCount how many hits were returned; empty if the search was refused or did not finish
 * @param finishedAt when the hits were returned; empty if the search was refused or did not finish
 * @param refusal why the search was refused, if it was
 */
public record SearchLogEntry(
    long id,
    OffsetDateTime searchedAt,
    String subject,
    @Nullable String username,
    @Nullable UUID caseId,
    String query,
    @Nullable Integer resultCount,
    @Nullable OffsetDateTime finishedAt,
    @Nullable String refusal) {}
