package com.blomict.elasticanalysis.ingest.kamer;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.blomict.elasticanalysis.ingest.Batch;
import com.blomict.elasticanalysis.ingest.CollectedDocument;
import com.blomict.elasticanalysis.ingest.Description;
import com.blomict.elasticanalysis.ingest.PoliteHttpClient;
import com.blomict.elasticanalysis.ingest.Withdrawal;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.time.Duration;
import java.time.InstantSource;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.springframework.util.unit.DataSize;

class KamerSyncFeedTest {

  private static final String LUISTERLIJN =
      "Convocatie petitieaanbieding Schrap de bezuiniging op de Luisterlijn d.d. 8 december 2026"
          + " | 13.15 uur.";

  private static final FakeKamerServer SERVER = startServer();

  private static FakeKamerServer startServer() {
    try {
      return FakeKamerServer.start();
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
  }

  @AfterAll
  static void stopServer() {
    SERVER.close();
  }

  private static KamerSyncFeed feed() {
    KamerProperties properties =
        new KamerProperties(
            SERVER.page(1), Duration.ZERO, 1, Duration.ZERO, DataSize.ofKilobytes(16), "test");
    PoliteHttpClient http =
        new PoliteHttpClient(
            HttpClient.newHttpClient(),
            "test",
            Duration.ZERO,
            1,
            Duration.ZERO,
            InstantSource.system(),
            duration -> {});
    return new KamerSyncFeed(properties, http);
  }

  @Test
  void namesItselfAndStartsAtTheConfiguredPage() {
    KamerSyncFeed feed = feed();

    assertEquals("tweedekamer", feed.name());
    assertEquals(SERVER.page(1).toString(), feed.startCursor());
  }

  @Test
  void turnsAPageIntoChangesInFeedOrder() throws Exception {
    Batch batch = feed().fetch(SERVER.page(1).toString());

    assertEquals(3, batch.changes().size());
    CollectedDocument a = assertInstanceOf(CollectedDocument.class, batch.changes().get(0));
    assertEquals(FakeKamerServer.A, a.sourceId());
    assertEquals(
        URI.create(SERVER.page(1).resolve("/SyncFeed/2.0/Resources/") + FakeKamerServer.A),
        a.sourceUrl());
    assertEquals("application/pdf", a.mediaType());
    assertArrayEquals(FakeKamerServer.file(FakeKamerServer.A), a.content());
    assertEquals(
        new Description(
            LUISTERLIJN,
            LUISTERLIJN,
            "Convocatie commissieactiviteit",
            "2026-11-26T00:00:00",
            "2026D61317"),
        a.description(),
        "without a titel, the onderwerp is the title");
    assertEquals(new Withdrawal(FakeKamerServer.X), batch.changes().get(1));
    CollectedDocument b = assertInstanceOf(CollectedDocument.class, batch.changes().get(2));
    assertEquals(FakeKamerServer.B, b.sourceId());
    assertEquals(2, batch.skipped(), "C has no file and D is over the size limit");
    assertEquals(SERVER.page(2).toString(), batch.nextCursor());
    assertFalse(batch.caughtUp());
  }

  @Test
  void theLastPageResumesFromItsResumeLink() throws Exception {
    Batch batch = feed().fetch(SERVER.page(2).toString());

    assertEquals(3, batch.changes().size());
    CollectedDocument a = assertInstanceOf(CollectedDocument.class, batch.changes().get(1));
    assertEquals("Convocatie petitieaanbieding Luisterlijn", a.description().title());
    assertArrayEquals(FakeKamerServer.file(FakeKamerServer.A_V2), a.content());
    assertEquals(new Withdrawal(FakeKamerServer.B), batch.changes().get(2));
    assertEquals(SERVER.page(3).toString(), batch.nextCursor());
    assertTrue(batch.caughtUp());
  }

  @Test
  void aPageWithoutLinksIsResumedFromItself() throws Exception {
    Batch batch = feed().fetch(SERVER.page(5).toString());

    CollectedDocument e = assertInstanceOf(CollectedDocument.class, batch.changes().get(0));
    assertEquals("application/octet-stream", e.mediaType());
    assertEquals(
        new Description(FakeKamerServer.E, null, null, null, null),
        e.description(),
        "with nothing else to go on, the identifier is the title");
    assertEquals(SERVER.page(5).toString(), batch.nextCursor());
    assertTrue(batch.caughtUp());
  }

  @Test
  void refusesUrlsOutsideTheConfiguredHost() {
    KamerSyncFeed feed = feed();

    assertThrows(
        IOException.class,
        () -> feed.fetch("https://example.org/SyncFeed/2.0/Feed?skiptoken=1&category=Document"));
    // Page 4 itself is fine, but its next link points elsewhere.
    assertThrows(IOException.class, () -> feed.fetch(SERVER.page(4).toString()));
  }
}
