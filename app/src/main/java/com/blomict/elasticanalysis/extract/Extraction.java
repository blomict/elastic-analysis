package com.blomict.elasticanalysis.extract;

import org.jspecify.annotations.Nullable;

/**
 * The text extracted from one original, and how it was obtained.
 *
 * @param status how the extraction ended
 * @param text the extracted text; empty unless the status {@link ExtractionStatus#hasText() has
 *     text}
 * @param extractor the tool and version that produced it, such as {@code Apache Tika 4.2.0}
 * @param problem why the text is incomplete or missing, if it is
 */
public record Extraction(
    ExtractionStatus status, String text, String extractor, @Nullable String problem) {}
