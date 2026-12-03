package com.blomict.elasticanalysis.extract;

import com.blomict.elasticanalysis.provenance.ContentHash;
import com.blomict.elasticanalysis.search.DocumentIndex;
import java.io.IOException;
import java.time.Instant;
import java.util.Optional;
import org.springframework.stereotype.Service;

/**
 * Gives each stored original its text: read once with Tika, stored next to the original's hash, and
 * reused for every document with the same bytes.
 */
@Service
public class ExtractionService {

  private final TextExtractor extractor;
  private final TextStore texts;
  private final DocumentIndex index;

  /**
   * Creates the service.
   *
   * @param extractor reads files
   * @param texts where extracted text is kept
   * @param index the search index, for backfilled text
   */
  public ExtractionService(TextExtractor extractor, TextStore texts, DocumentIndex index) {
    this.extractor = extractor;
    this.texts = texts;
    this.index = index;
  }

  /**
   * Returns the text of an original, reading it only if it has not been read before.
   *
   * @param hash the original's hash
   * @param content the original's bytes
   * @param mediaType the media type its source declares
   * @return the stored or new extraction
   * @throws InterruptedException if the thread is interrupted while waiting
   */
  public Extraction textFor(ContentHash hash, byte[] content, String mediaType)
      throws InterruptedException {
    Optional<Extraction> stored = texts.find(hash);
    if (stored.isPresent()) {
      return stored.get();
    }
    Extraction extraction = extractor.extract(content, mediaType);
    texts.save(hash, extraction, Instant.now());
    return extraction;
  }

  /**
   * Reads stored originals that have no text yet, such as those collected before extraction
   * existed, and adds their text to every index entry with the same hash. Nothing is downloaded
   * again.
   *
   * @param limit the most originals to read in this run
   * @return what the run did
   * @throws IOException if Elasticsearch cannot be reached
   * @throws InterruptedException if the thread is interrupted while waiting
   */
  public synchronized BackfillReport backfill(int limit) throws IOException, InterruptedException {
    int processed = 0;
    int withText = 0;
    for (ContentHash hash : texts.pending(limit)) {
      Extraction extraction = textFor(hash, texts.content(hash), texts.mediaType(hash));
      processed++;
      if (extraction.status().hasText()) {
        index.addText(hash.hex(), extraction.text());
        withText++;
      }
    }
    return new BackfillReport(processed, withText, processed - withText);
  }
}
