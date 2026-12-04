package com.blomict.elasticanalysis.search;

import org.jspecify.annotations.Nullable;

/**
 * Who searched, as their access token says.
 *
 * @param subject the token's subject: the person's stable identifier at the identity provider
 * @param username the person's username, if the token carries one
 */
public record Searcher(String subject, @Nullable String username) {}
