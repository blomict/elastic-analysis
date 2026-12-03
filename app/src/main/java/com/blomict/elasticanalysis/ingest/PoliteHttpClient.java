package com.blomict.elasticanalysis.ingest;

import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.time.Instant;
import java.time.InstantSource;
import java.util.Optional;
import org.jspecify.annotations.Nullable;

/**
 * Fetches public URLs the way a guest should: one request at a time, at most one per interval, a
 * user agent that says who is asking, and retries with exponential backoff when the server is busy
 * (429) or failing (5xx). A server's {@code Retry-After} in seconds is honoured.
 */
public final class PoliteHttpClient {

  /** Waits for a duration; tests replace it so that they run without real delays. */
  @FunctionalInterface
  public interface Sleeper {

    /**
     * Waits.
     *
     * @param duration how long to wait
     * @throws InterruptedException if the thread is interrupted while waiting
     */
    void sleep(Duration duration) throws InterruptedException;
  }

  private static final int HTTP_OK = 200;
  private static final int HTTP_TOO_MANY_REQUESTS = 429;
  private static final int HTTP_SERVER_ERROR = 500;
  private static final Duration REQUEST_TIMEOUT = Duration.ofMinutes(2);
  private static final int MAX_RETRY_AFTER_DIGITS = 5;

  private final HttpClient http;
  private final String userAgent;
  private final Duration interval;
  private final int maxAttempts;
  private final Duration initialBackoff;
  private final InstantSource clock;
  private final Sleeper sleeper;
  private @Nullable Instant lastRequest;

  /**
   * Creates a client.
   *
   * @param http the JDK client that sends the requests; it should not follow redirects
   * @param userAgent sent with every request
   * @param interval the least time between the starts of two requests
   * @param maxAttempts how many times one GET is tried before giving up; at least 1
   * @param initialBackoff the wait before the first retry; each later retry waits twice as long
   * @param clock the time source for the interval
   * @param sleeper how to wait
   */
  public PoliteHttpClient(
      HttpClient http,
      String userAgent,
      Duration interval,
      int maxAttempts,
      Duration initialBackoff,
      InstantSource clock,
      Sleeper sleeper) {
    if (maxAttempts < 1) {
      throw new IllegalArgumentException("maxAttempts must be at least 1, was " + maxAttempts);
    }
    this.http = http;
    this.userAgent = userAgent;
    this.interval = interval;
    this.maxAttempts = maxAttempts;
    this.initialBackoff = initialBackoff;
    this.clock = clock;
    this.sleeper = sleeper;
  }

  /**
   * Fetches a URL and returns its body.
   *
   * @param uri the URL
   * @param maxBytes the longest body accepted; less than {@link Integer#MAX_VALUE}
   * @return the body of a 200 OK answer
   * @throws HttpStatusException if the last answer was not 200 OK
   * @throws ResponseTooLargeException if the body is longer than {@code maxBytes}
   * @throws IOException if the server cannot be reached after every attempt
   * @throws InterruptedException if the thread is interrupted while waiting
   */
  public synchronized byte[] get(URI uri, int maxBytes) throws IOException, InterruptedException {
    if (maxBytes < 0 || maxBytes == Integer.MAX_VALUE) {
      throw new IllegalArgumentException("maxBytes out of range: " + maxBytes);
    }
    HttpRequest request =
        HttpRequest.newBuilder(uri)
            .timeout(REQUEST_TIMEOUT)
            .header("User-Agent", userAgent)
            .GET()
            .build();
    for (int attempt = 1; ; attempt++) {
      waitForTurn();
      HttpResponse<InputStream> response;
      try {
        response = http.send(request, HttpResponse.BodyHandlers.ofInputStream());
      } catch (IOException e) {
        if (attempt == maxAttempts) {
          throw e;
        }
        sleeper.sleep(backoff(attempt));
        continue;
      }
      try (InputStream body = response.body()) {
        int status = response.statusCode();
        if (status == HTTP_OK) {
          return readAtMost(body, uri, maxBytes);
        }
        if (!isRetryable(status) || attempt == maxAttempts) {
          throw new HttpStatusException(uri, status);
        }
      }
      Duration hint = retryAfter(response);
      sleeper.sleep(hint == null ? backoff(attempt) : hint);
    }
  }

  private void waitForTurn() throws InterruptedException {
    Instant previous = lastRequest;
    if (previous != null) {
      Duration elapsed = Duration.between(previous, clock.instant());
      if (elapsed.compareTo(interval) < 0) {
        sleeper.sleep(interval.minus(elapsed));
      }
    }
    lastRequest = clock.instant();
  }

  private Duration backoff(int attempt) {
    return initialBackoff.multipliedBy(1L << (attempt - 1));
  }

  private static boolean isRetryable(int status) {
    return status == HTTP_TOO_MANY_REQUESTS || status >= HTTP_SERVER_ERROR;
  }

  /** Reads a {@code Retry-After} given in seconds; the HTTP-date form falls back to backoff. */
  private static @Nullable Duration retryAfter(HttpResponse<?> response) {
    Optional<String> header = response.headers().firstValue("Retry-After");
    if (header.isEmpty()) {
      return null;
    }
    String value = header.get().strip();
    if (value.isEmpty()
        || value.length() > MAX_RETRY_AFTER_DIGITS
        || !value.chars().allMatch(Character::isDigit)) {
      return null;
    }
    return Duration.ofSeconds(Long.parseLong(value));
  }

  private static byte[] readAtMost(InputStream body, URI uri, int maxBytes) throws IOException {
    byte[] bytes = body.readNBytes(maxBytes + 1);
    if (bytes.length > maxBytes) {
      throw new ResponseTooLargeException(uri, maxBytes);
    }
    return bytes;
  }
}
