package com.blomict.elasticanalysis.ingest.kamer;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class KamerFeedParserTest {

  private static final URI BASE = URI.create("https://gegevensmagazijn.tweedekamer.nl");
  private static final String LUISTERLIJN =
      "Convocatie petitieaanbieding Schrap de bezuiniging op de Luisterlijn d.d. 8 december 2026"
          + " | 13.15 uur.";

  private final KamerFeedParser parser = new KamerFeedParser();

  @Test
  void readsEntriesAndTheNextPage() throws FeedFormatException {
    FeedPage page = parser.parse(FakeKamerServer.page(1, BASE));

    List<FeedEntry> entries = page.entries();
    assertEquals(5, entries.size());
    assertEquals(
        new FeedEntry(
            FakeKamerServer.A,
            false,
            "application/pdf",
            URI.create(BASE + "/SyncFeed/2.0/Resources/" + FakeKamerServer.A),
            null,
            LUISTERLIJN,
            "Convocatie commissieactiviteit",
            "2026-11-26T00:00:00",
            "2026D61317"),
        entries.get(0));
    assertEquals(
        new FeedEntry(FakeKamerServer.X, true, null, null, null, null, null, null, null),
        entries.get(1));
    assertNull(entries.get(3).enclosure(), "C has no file");
    assertEquals(
        URI.create(BASE + "/SyncFeed/2.0/Feed?skiptoken=2&category=Document"), page.next());
    assertNull(page.resume());
  }

  @Test
  void readsTheResumeLinkOfTheLastPage() throws FeedFormatException {
    FeedPage page = parser.parse(FakeKamerServer.page(3, BASE));

    assertTrue(page.entries().isEmpty());
    assertNull(page.next());
    assertEquals(
        URI.create(BASE + "/SyncFeed/2.0/Feed?skiptoken=3&category=Document"), page.resume());
  }

  @ParameterizedTest
  @ValueSource(
      strings = {
        "not xml at all",
        "<html xmlns=\"http://www.w3.org/1999/xhtml\"/>",
        // XXE: a declared external entity must never be read.
        "<?xml version=\"1.0\"?><!DOCTYPE feed [<!ENTITY xxe SYSTEM \"file:///etc/passwd\">]>"
            + "<feed xmlns=\"http://www.w3.org/2005/Atom\"><title>&xxe;</title></feed>",
        "<feed xmlns=\"http://www.w3.org/2005/Atom\"><link rel=\"next\"/></feed>",
        "<feed xmlns=\"http://www.w3.org/2005/Atom\"><link rel=\"next\" href=\"http://a b/\"/></feed>",
        "<feed xmlns=\"http://www.w3.org/2005/Atom\"><entry><title>t</title></entry></feed>",
        "<feed xmlns=\"http://www.w3.org/2005/Atom\"><entry><content>"
            + "<document xmlns=\"http://www.tweedekamer.nl/xsd/tkData/v1-0\"/></content></entry></feed>"
      })
  void rejectsWhatIsNotASyncFeedPage(String xml) {
    assertThrows(
        FeedFormatException.class, () -> parser.parse(xml.getBytes(StandardCharsets.UTF_8)));
  }
}
