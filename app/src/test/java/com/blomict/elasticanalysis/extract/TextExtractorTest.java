package com.blomict.elasticanalysis.extract;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.blomict.elasticanalysis.ingest.kamer.FakeKamerServer;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Set;
import java.util.concurrent.RejectedExecutionException;
import org.apache.tika.exception.TikaException;
import org.apache.tika.io.TikaInputStream;
import org.apache.tika.metadata.Metadata;
import org.apache.tika.mime.MediaType;
import org.apache.tika.parser.AutoDetectParser;
import org.apache.tika.parser.ParseContext;
import org.apache.tika.parser.Parser;
import org.apache.tika.sax.XHTMLContentHandler;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.xml.sax.ContentHandler;
import org.xml.sax.SAXException;
import org.xml.sax.helpers.AttributesImpl;

class TextExtractorTest {

  private static final String PDF = "application/pdf";
  private static final String DOCX =
      "application/vnd.openxmlformats-officedocument.wordprocessingml.document";
  private static final Duration TIMEOUT = Duration.ofSeconds(30);

  private final TextExtractor extractor =
      new TextExtractor(new AutoDetectParser(), TIMEOUT, 10_000);

  @AfterEach
  void close() {
    extractor.close();
  }

  @Test
  void readsTheTextOfAPdf() throws InterruptedException {
    Extraction extraction = extractor.extract(FakeKamerServer.fixture("a-v2.pdf"), PDF);

    assertEquals(ExtractionStatus.EXTRACTED, extraction.status());
    assertTrue(extraction.status().hasText());
    assertTrue(extraction.text().contains("De hoorzitting begint"), extraction::text);
    assertTrue(extraction.extractor().startsWith("Apache Tika "), extraction::extractor);
    assertEquals(extractor.extractor(), extraction.extractor());
    assertNull(extraction.problem());
  }

  @Test
  void readsTheTextOfAWordFile() throws InterruptedException {
    Extraction extraction = extractor.extract(FakeKamerServer.fixture("b.docx"), DOCX);

    assertEquals(ExtractionStatus.EXTRACTED, extraction.status());
    assertTrue(extraction.text().contains("Brief regering over omroepen."), extraction::text);
  }

  @Test
  void aPdfWithoutATextLayerIsEmpty() throws InterruptedException {
    Extraction extraction = extractor.extract(FakeKamerServer.fixture("a-v1.pdf"), PDF);

    assertEquals(ExtractionStatus.EMPTY, extraction.status());
    assertFalse(extraction.status().hasText());
    assertEquals("", extraction.text());
  }

  @Test
  void anUnreadableFileFailsWithoutAnException() throws InterruptedException {
    byte[] broken = "%PDF-1.7\nthis is not really a pdf\n".getBytes(StandardCharsets.US_ASCII);

    Extraction extraction = extractor.extract(broken, PDF);

    assertEquals(ExtractionStatus.FAILED, extraction.status());
    assertEquals("", extraction.text());
    assertNotNull(extraction.problem());
  }

  @Test
  void stopsAtTheCharacterLimit() throws InterruptedException {
    try (TextExtractor small = new TextExtractor(new AutoDetectParser(), TIMEOUT, 20)) {
      Extraction extraction = small.extract(FakeKamerServer.fixture("a-v2.pdf"), PDF);

      assertEquals(ExtractionStatus.TRUNCATED, extraction.status());
      assertTrue(extraction.status().hasText(), "a truncated text is still indexed");
      assertTrue(extraction.text().length() <= 20, extraction::text);
      assertTrue(extraction.text().startsWith("Convocatie"), extraction::text);
      assertEquals("stopped after 20 characters", extraction.problem());
    }
  }

  @Test
  void givesUpOnASlowFile() throws InterruptedException {
    try (TextExtractor impatient =
        new TextExtractor(new SlowParser(), Duration.ofMillis(100), 1_000)) {
      Extraction extraction = impatient.extract(new byte[] {1}, PDF);

      assertEquals(ExtractionStatus.TIMED_OUT, extraction.status());
      assertEquals("no result within PT0.1S", extraction.problem());
    }
  }

  @Test
  void removesNulCharactersThatPostgresqlCannotStore() throws InterruptedException {
    try (TextExtractor raw = new TextExtractor(new NulParser(), TIMEOUT, 1_000)) {
      assertEquals("ab", raw.extract(new byte[] {1}, PDF).text());
    }
  }

  @Test
  void rejectsWorkAfterClosingAndAnInvalidLimit() {
    extractor.close();

    assertThrows(RejectedExecutionException.class, () -> extractor.extract(new byte[] {1}, PDF));
    assertThrows(
        IllegalArgumentException.class,
        () -> new TextExtractor(new AutoDetectParser(), TIMEOUT, 0));
  }

  /** A parser that takes longer than any test waits, and stops when interrupted. */
  private static final class SlowParser implements Parser {

    private static final long serialVersionUID = 1L;

    @Override
    public Set<MediaType> getSupportedTypes(ParseContext context) {
      return Set.of(MediaType.application("pdf"));
    }

    @Override
    public void parse(
        TikaInputStream stream, ContentHandler handler, Metadata metadata, ParseContext context)
        throws TikaException {
      try {
        Thread.sleep(Duration.ofMinutes(1));
      } catch (InterruptedException e) {
        Thread.currentThread().interrupt();
        throw new TikaException("interrupted", e);
      }
    }
  }

  /**
   * A parser that writes a NUL character straight into the body, as a careless parser could; Tika's
   * own parsers replace such characters before they get this far.
   */
  private static final class NulParser implements Parser {

    private static final long serialVersionUID = 1L;

    @Override
    public Set<MediaType> getSupportedTypes(ParseContext context) {
      return Set.of(MediaType.application("pdf"));
    }

    @Override
    public void parse(
        TikaInputStream stream, ContentHandler handler, Metadata metadata, ParseContext context)
        throws SAXException {
      AttributesImpl none = new AttributesImpl();
      handler.startDocument();
      handler.startElement(XHTMLContentHandler.XHTML, "html", "html", none);
      handler.startElement(XHTMLContentHandler.XHTML, "body", "body", none);
      char[] text = {'a', '\0', 'b'};
      handler.characters(text, 0, text.length);
      handler.endElement(XHTMLContentHandler.XHTML, "body", "body");
      handler.endElement(XHTMLContentHandler.XHTML, "html", "html");
      handler.endDocument();
    }
  }
}
