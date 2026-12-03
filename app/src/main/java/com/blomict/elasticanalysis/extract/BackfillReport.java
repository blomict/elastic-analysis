package com.blomict.elasticanalysis.extract;

/**
 * What one backfill run did.
 *
 * @param processed how many stored originals were read
 * @param withText how many gave text, which was added to the index
 * @param withoutText how many gave no text: empty, unreadable or too slow
 */
public record BackfillReport(int processed, int withText, int withoutText) {}
