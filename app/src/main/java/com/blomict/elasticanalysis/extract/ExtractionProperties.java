package com.blomict.elasticanalysis.extract;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Settings of text extraction, under {@code elastic-analysis.extraction}.
 *
 * @param timeout how long one file may take; a slower file is recorded as timed out
 * @param maxCharacters the most characters kept per file; the rest is left out
 */
@ConfigurationProperties("elastic-analysis.extraction")
public record ExtractionProperties(
    @DefaultValue("60s") Duration timeout, @DefaultValue("500000") int maxCharacters) {}
