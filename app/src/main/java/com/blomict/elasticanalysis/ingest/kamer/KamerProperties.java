package com.blomict.elasticanalysis.ingest.kamer;

import java.net.URI;
import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.util.unit.DataSize;

/**
 * Settings of the Tweede Kamer plug-in, under {@code elastic-analysis.kamer}.
 *
 * @param startUrl the first SyncFeed page when nothing has been collected yet; the default starts
 *     in late November 2026 rather than in 2019, so a first run shows current documents
 * @param requestInterval the least time between two requests to the Kamer
 * @param maxAttempts how often one request is tried before giving up
 * @param initialBackoff the wait before the first retry; it doubles for each later one
 * @param maxFileSize files larger than this are skipped
 * @param userAgent sent with every request, so the Kamer can see who is collecting
 */
@ConfigurationProperties("elastic-analysis.kamer")
public record KamerProperties(
    @DefaultValue(
            "https://gegevensmagazijn.tweedekamer.nl/SyncFeed/2.0/Feed?skiptoken=27450000&category=Document")
        URI startUrl,
    @DefaultValue("1s") Duration requestInterval,
    @DefaultValue("4") int maxAttempts,
    @DefaultValue("2s") Duration initialBackoff,
    @DefaultValue("50MB") DataSize maxFileSize,
    @DefaultValue("elastic-analysis (+https://github.com/blomict/elastic-analysis)")
        String userAgent) {}
