package com.blomict.elasticanalysis.ingest.kamer;

import com.blomict.elasticanalysis.ingest.Batch;
import com.blomict.elasticanalysis.ingest.Change;
import com.blomict.elasticanalysis.ingest.CollectedDocument;
import com.blomict.elasticanalysis.ingest.Description;
import com.blomict.elasticanalysis.ingest.PoliteHttpClient;
import com.blomict.elasticanalysis.ingest.ResponseTooLargeException;
import com.blomict.elasticanalysis.ingest.SourcePlugin;
import com.blomict.elasticanalysis.ingest.Withdrawal;
import java.io.IOException;
import java.net.URI;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * Collects documents from the Tweede Kamer's open data SyncFeed (CC0, no registration). One batch
 * is one feed page of up to 250 entries; the cursor is the next page's URL as the feed gives it.
 * Every URL is checked against the configured host before it is fetched, so a page cannot send the
 * collector elsewhere.
 */
@Component
public final class KamerSyncFeed implements SourcePlugin {

  /** The source's name. */
  public static final String NAME = "tweedekamer";

  private static final Logger LOG = LoggerFactory.getLogger(KamerSyncFeed.class);
  private static final int MAX_PAGE_BYTES = 16 * 1024 * 1024;
  private static final String UNKNOWN_MEDIA_TYPE = "application/octet-stream";

  private final KamerProperties properties;
  private final PoliteHttpClient http;
  private final KamerFeedParser parser = new KamerFeedParser();
  private final int maxFileBytes;

  /**
   * Creates the plug-in.
   *
   * @param properties its settings
   * @param kamerHttpClient the client for the Kamer's servers
   */
  public KamerSyncFeed(KamerProperties properties, PoliteHttpClient kamerHttpClient) {
    this.properties = properties;
    this.http = kamerHttpClient;
    this.maxFileBytes = Math.toIntExact(properties.maxFileSize().toBytes());
  }

  @Override
  public String name() {
    return NAME;
  }

  @Override
  public String startCursor() {
    return properties.startUrl().toString();
  }

  @Override
  public Batch fetch(String cursor) throws IOException, InterruptedException {
    URI page = URI.create(cursor);
    requireAllowed(page);
    FeedPage feed = parser.parse(http.get(page, MAX_PAGE_BYTES));
    List<Change> changes = new ArrayList<>();
    int skipped = 0;
    for (FeedEntry entry : feed.entries()) {
      if (entry.deleted()) {
        changes.add(new Withdrawal(entry.id()));
        continue;
      }
      CollectedDocument document = download(entry);
      if (document == null) {
        skipped++;
      } else {
        changes.add(document);
      }
    }
    URI next = feed.next();
    URI after = next != null ? next : Objects.requireNonNullElse(feed.resume(), page);
    requireAllowed(after);
    return new Batch(changes, skipped, after.toString(), next == null);
  }

  private @Nullable CollectedDocument download(FeedEntry entry)
      throws IOException, InterruptedException {
    URI file = entry.enclosure();
    if (file == null) {
      LOG.warn("Skipping document {}: the feed gives no file", entry.id());
      return null;
    }
    byte[] content;
    try {
      requireAllowed(file);
      content = http.get(file, maxFileBytes);
    } catch (ResponseTooLargeException e) {
      LOG.warn("Skipping document {}: {}", entry.id(), e.getMessage());
      return null;
    }
    String mediaType = entry.mediaType();
    return new CollectedDocument(
        entry.id(),
        file,
        mediaType == null ? UNKNOWN_MEDIA_TYPE : mediaType,
        content,
        describe(entry));
  }

  private static Description describe(FeedEntry entry) {
    String title = entry.title();
    if (title == null) {
      title = entry.subject();
    }
    if (title == null) {
      title = Objects.requireNonNullElse(entry.reference(), entry.id());
    }
    return new Description(title, entry.subject(), entry.kind(), entry.date(), entry.reference());
  }

  /** Refuses any URL outside the scheme, host and port of the configured start URL. */
  private void requireAllowed(URI uri) throws IOException {
    String allowed = origin(properties.startUrl());
    if (!allowed.equals(origin(uri))) {
      throw new IOException("refusing a URL outside " + allowed + ": " + uri);
    }
  }

  private static String origin(URI uri) {
    return uri.getScheme() + "://" + uri.getRawAuthority();
  }
}
