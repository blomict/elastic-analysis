package com.blomict.elasticanalysis.ingest;

import com.blomict.elasticanalysis.extract.Extraction;
import com.blomict.elasticanalysis.extract.ExtractionService;
import com.blomict.elasticanalysis.search.DocumentIndex;
import com.blomict.elasticanalysis.search.IndexedDocument;
import java.io.IOException;
import java.time.Instant;
import java.util.Optional;
import org.springframework.stereotype.Service;

/**
 * Runs a source plug-in: fetches batches from the stored cursor, keeps each original with its
 * provenance, extracts its text, indexes it, removes withdrawn documents from the index, and saves
 * the cursor after every batch so that a crash repeats at most one batch.
 */
@Service
public class IngestService {

  private final DocumentStore documents;
  private final CursorStore cursors;
  private final DocumentIndex index;
  private final ExtractionService extraction;

  /**
   * Creates the service.
   *
   * @param documents where originals are kept
   * @param cursors where resume positions are kept
   * @param index the search index
   * @param extraction gives each original its text
   */
  public IngestService(
      DocumentStore documents,
      CursorStore cursors,
      DocumentIndex index,
      ExtractionService extraction) {
    this.documents = documents;
    this.cursors = cursors;
    this.index = index;
    this.extraction = extraction;
  }

  /**
   * Collects up to a number of batches from a source, stopping early once it is caught up. One run
   * at a time, so two callers never fetch the same batch.
   *
   * @param plugin the source
   * @param maxBatches the most batches to fetch; at least 1
   * @return what the run did
   * @throws IOException if the source, the database or the index fails
   * @throws InterruptedException if the thread is interrupted while waiting
   */
  public synchronized IngestReport run(SourcePlugin plugin, int maxBatches)
      throws IOException, InterruptedException {
    String source = plugin.name();
    String cursor = cursors.load(source).orElseGet(plugin::startCursor);
    int batches = 0;
    int stored = 0;
    int unchanged = 0;
    int withdrawn = 0;
    int skipped = 0;
    boolean caughtUp = false;
    while (batches < maxBatches && !caughtUp) {
      Batch batch = plugin.fetch(cursor);
      batches++;
      for (Change change : batch.changes()) {
        switch (change) {
          case CollectedDocument document -> {
            if (collect(source, document)) {
              stored++;
            } else {
              unchanged++;
            }
          }
          case Withdrawal withdrawal -> {
            if (withdraw(source, withdrawal)) {
              withdrawn++;
            }
          }
        }
      }
      skipped += batch.skipped();
      cursor = batch.nextCursor();
      cursors.save(source, cursor, Instant.now());
      caughtUp = batch.caughtUp();
    }
    return new IngestReport(source, batches, stored, unchanged, withdrawn, skipped, caughtUp);
  }

  private boolean collect(String source, CollectedDocument document)
      throws IOException, InterruptedException {
    Optional<StoredDocument> stored = documents.store(source, document, Instant.now());
    if (stored.isEmpty()) {
      return false;
    }
    StoredDocument version = stored.get();
    Extraction text =
        extraction.textFor(version.contentHash(), document.content(), document.mediaType());
    if (version.replacesEarlierVersion()) {
      index.remove(source, document.sourceId());
    }
    index.add(indexEntry(source, document, version, text));
    documents.markIndexed(version.id(), Instant.now());
    return true;
  }

  private static IndexedDocument indexEntry(
      String source, CollectedDocument document, StoredDocument stored, Extraction text) {
    Description description = document.description();
    return new IndexedDocument(
        stored.id().toString(),
        source,
        document.sourceId(),
        document.sourceUrl().toString(),
        stored.contentHash().hex(),
        document.mediaType(),
        stored.collectedAt().toString(),
        description.title(),
        description.subject(),
        description.kind(),
        description.date(),
        description.reference(),
        text.status().hasText() ? text.text() : null);
  }

  private boolean withdraw(String source, Withdrawal withdrawal) throws IOException {
    if (documents.withdraw(source, withdrawal.sourceId(), Instant.now()) == 0) {
      return false;
    }
    index.remove(source, withdrawal.sourceId());
    return true;
  }
}
