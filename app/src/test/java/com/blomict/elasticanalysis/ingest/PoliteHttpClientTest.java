package com.blomict.elasticanalysis.ingest;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.io.OutputStream;
import java.io.UncheckedIOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.URI;
import java.net.http.HttpClient;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.concurrent.ConcurrentLinkedDeque;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicReference;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class PoliteHttpClientTest {

  private static final Duration BACKOFF = Duration.ofSeconds(2);

  /** One scripted answer of the test server. */
  private record Reply(int status, @Nullable String retryAfter, String body) {}

  private final Deque<Reply> replies = new ConcurrentLinkedDeque<>();
  private final List<String> userAgents = new CopyOnWriteArrayList<>();
  private final List<Duration> sleeps = new ArrayList<>();
  private final AtomicReference<Instant> now =
      new AtomicReference<>(Instant.parse("2026-12-03T12:00:00Z"));
  private final HttpServer server = startServer();
  private final URI uri =
      URI.create(
          "http://"
              + InetAddress.getLoopbackAddress().getHostAddress()
              + ":"
              + server.getAddress().getPort()
              + "/file");

  private HttpServer startServer() {
    try {
      HttpServer created =
          HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
      created.createContext("/", this::answer);
      created.start();
      return created;
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
  }

  @AfterEach
  void stopServer() {
    server.stop(0);
  }

  private void answer(HttpExchange exchange) throws IOException {
    try (exchange) {
      userAgents.add(String.valueOf(exchange.getRequestHeaders().getFirst("User-Agent")));
      Reply reply = replies.removeFirst();
      String retryAfter = reply.retryAfter();
      if (retryAfter != null) {
        exchange.getResponseHeaders().add("Retry-After", retryAfter);
      }
      byte[] body = reply.body().getBytes(StandardCharsets.UTF_8);
      exchange.sendResponseHeaders(reply.status(), body.length == 0 ? -1 : body.length);
      try (OutputStream out = exchange.getResponseBody()) {
        out.write(body);
      }
    }
  }

  private void reply(int status, @Nullable String retryAfter, String body) {
    replies.addLast(new Reply(status, retryAfter, body));
  }

  private PoliteHttpClient client(Duration interval, int maxAttempts) {
    return new PoliteHttpClient(
        HttpClient.newHttpClient(),
        "elastic-analysis-test",
        interval,
        maxAttempts,
        BACKOFF,
        now::get,
        sleeps::add);
  }

  @Test
  void returnsTheBodyAndSaysWhoIsAsking() throws Exception {
    reply(200, null, "hello");

    byte[] body = client(Duration.ZERO, 1).get(uri, 5);

    assertArrayEquals("hello".getBytes(StandardCharsets.UTF_8), body);
    assertEquals(List.of("elastic-analysis-test"), userAgents);
    assertEquals(List.of(), sleeps);
  }

  @Test
  void keepsTheIntervalBetweenRequests() throws Exception {
    PoliteHttpClient client = client(Duration.ofSeconds(1), 1);
    reply(200, null, "one");
    reply(200, null, "two");
    reply(200, null, "three");

    client.get(uri, 100);
    now.set(now.get().plusMillis(300));
    client.get(uri, 100);
    now.set(now.get().plusSeconds(5));
    client.get(uri, 100);

    assertEquals(List.of(Duration.ofMillis(700)), sleeps);
  }

  @Test
  void honoursRetryAfterWhenTheServerIsBusy() throws Exception {
    reply(429, "7", "");
    reply(200, null, "done");

    client(Duration.ZERO, 2).get(uri, 100);

    assertEquals(List.of(Duration.ofSeconds(7)), sleeps);
  }

  @Test
  void backsOffExponentiallyOnServerErrors() throws Exception {
    reply(503, null, "");
    reply(502, null, "");
    reply(200, null, "done");

    client(Duration.ZERO, 3).get(uri, 100);

    assertEquals(List.of(BACKOFF, BACKOFF.multipliedBy(2)), sleeps);
  }

  @ParameterizedTest
  @ValueSource(strings = {"Wed, 21 Oct 2026 07:28:00 GMT", "123456"})
  void backsOffWhenRetryAfterIsNotAShortNumberOfSeconds(String retryAfter) throws Exception {
    reply(503, retryAfter, "");
    reply(200, null, "done");

    client(Duration.ZERO, 2).get(uri, 100);

    assertEquals(List.of(BACKOFF), sleeps);
  }

  @Test
  void doesNotRetryAClientError() {
    reply(404, null, "");

    HttpStatusException e =
        assertThrows(HttpStatusException.class, () -> client(Duration.ZERO, 3).get(uri, 100));

    assertEquals(404, e.status());
    assertEquals(List.of(), sleeps);
  }

  @Test
  void givesUpAfterTheLastAttempt() {
    reply(503, null, "");
    reply(503, null, "");

    HttpStatusException e =
        assertThrows(HttpStatusException.class, () -> client(Duration.ZERO, 2).get(uri, 100));

    assertEquals(503, e.status());
    assertEquals(List.of(BACKOFF), sleeps);
  }

  @Test
  void refusesABodyOverTheLimit() throws Exception {
    reply(200, null, "0123456789");
    reply(200, null, "0123456789");
    PoliteHttpClient client = client(Duration.ZERO, 1);

    assertEquals(10, client.get(uri, 10).length);
    assertThrows(ResponseTooLargeException.class, () -> client.get(uri, 9));
  }

  @Test
  void retriesWhenTheServerCannotBeReached() throws IOException {
    int closedPort;
    try (ServerSocket socket = new ServerSocket(0, 1, InetAddress.getLoopbackAddress())) {
      closedPort = socket.getLocalPort();
    }
    URI unreachable =
        URI.create(
            "http://" + InetAddress.getLoopbackAddress().getHostAddress() + ":" + closedPort + "/");

    assertThrows(IOException.class, () -> client(Duration.ZERO, 2).get(unreachable, 100));
    assertEquals(List.of(BACKOFF), sleeps);
  }

  @Test
  void rejectsArgumentsOutOfRange() {
    assertThrows(IllegalArgumentException.class, () -> client(Duration.ZERO, 0));
    PoliteHttpClient client = client(Duration.ZERO, 1);
    assertThrows(IllegalArgumentException.class, () -> client.get(uri, -1));
    assertThrows(IllegalArgumentException.class, () -> client.get(uri, Integer.MAX_VALUE));
  }
}
