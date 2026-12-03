package com.blomict.elasticanalysis.extract;

import java.io.IOException;
import java.time.Duration;
import java.util.Objects;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import org.apache.tika.Tika;
import org.apache.tika.exception.TikaException;
import org.apache.tika.exception.WriteLimitReachedException;
import org.apache.tika.io.TikaInputStream;
import org.apache.tika.metadata.Metadata;
import org.apache.tika.metadata.TikaCoreProperties;
import org.apache.tika.parser.ParseContext;
import org.apache.tika.parser.Parser;
import org.apache.tika.sax.BodyContentHandler;
import org.xml.sax.SAXException;

/**
 * Extracts plain text from a file with Apache Tika, within a time limit and a character limit.
 *
 * <p>Parsing runs on a separate daemon thread so that a slow file can be given up on. Tika parses
 * in this process; a file built to exhaust memory or CPU is contained only by these limits and by
 * the collector's file size limit. Embedded files, such as attachments inside a PDF, are not
 * parsed.
 */
public final class TextExtractor implements AutoCloseable {

  private static final int MAX_PROBLEM_LENGTH = 500;

  private final Parser parser;
  private final Duration timeout;
  private final int maxCharacters;
  private final String extractor;
  private final ExecutorService executor =
      Executors.newCachedThreadPool(
          Thread.ofPlatform().name("text-extraction-", 0).daemon(true).factory());

  /**
   * Creates an extractor.
   *
   * @param parser the Tika parser, normally an {@code AutoDetectParser}
   * @param timeout how long one file may take
   * @param maxCharacters the most characters kept per file; at least 1
   */
  public TextExtractor(Parser parser, Duration timeout, int maxCharacters) {
    if (maxCharacters < 1) {
      throw new IllegalArgumentException("maxCharacters must be at least 1, was " + maxCharacters);
    }
    this.parser = parser;
    this.timeout = timeout;
    this.maxCharacters = maxCharacters;
    this.extractor = Tika.getString();
  }

  /**
   * Extracts the text of a file. A file that cannot be read gives a {@link ExtractionStatus#FAILED}
   * result rather than an exception, so that one bad file does not stop a collection run.
   *
   * @param content the file's bytes
   * @param mediaType the media type the source declares; Tika checks it against the bytes
   * @return the text and how it was obtained
   * @throws InterruptedException if the thread is interrupted while waiting
   */
  public Extraction extract(byte[] content, String mediaType) throws InterruptedException {
    Future<Extraction> parsing = executor.submit(() -> parse(content, mediaType));
    try {
      return parsing.get(timeout.toMillis(), TimeUnit.MILLISECONDS);
    } catch (TimeoutException e) {
      parsing.cancel(true);
      return failure(ExtractionStatus.TIMED_OUT, "no result within " + timeout);
    } catch (ExecutionException e) {
      Throwable cause = Objects.requireNonNullElse(e.getCause(), e);
      return failure(
          ExtractionStatus.FAILED, cause.getClass().getName() + ": " + cause.getMessage());
    }
  }

  /**
   * Returns the tool and version that produce the text.
   *
   * @return such as {@code Apache Tika 4.2.0}
   */
  public String extractor() {
    return extractor;
  }

  /** Stops the extraction threads; files still being read are given up on. */
  @Override
  public void close() {
    executor.shutdownNow();
  }

  private Extraction parse(byte[] content, String mediaType)
      throws IOException, SAXException, TikaException {
    BodyContentHandler handler = new BodyContentHandler(maxCharacters);
    Metadata metadata = new Metadata();
    metadata.set(TikaCoreProperties.CONTENT_TYPE_HINT, mediaType);
    boolean truncated = false;
    try (TikaInputStream in = TikaInputStream.get(content)) {
      parser.parse(in, handler, metadata, new ParseContext());
    } catch (SAXException | TikaException e) {
      if (!WriteLimitReachedException.isWriteLimitReached(e)) {
        throw e;
      }
      truncated = true;
    }
    // PostgreSQL text cannot hold NUL characters.
    String text = handler.toString().replace("\0", "").strip();
    if (truncated) {
      return new Extraction(
          ExtractionStatus.TRUNCATED,
          text,
          extractor,
          "stopped after " + maxCharacters + " characters");
    }
    return new Extraction(
        text.isEmpty() ? ExtractionStatus.EMPTY : ExtractionStatus.EXTRACTED,
        text,
        extractor,
        null);
  }

  private Extraction failure(ExtractionStatus status, String problem) {
    return new Extraction(
        status,
        "",
        extractor,
        problem.substring(0, Math.min(problem.length(), MAX_PROBLEM_LENGTH)));
  }
}
