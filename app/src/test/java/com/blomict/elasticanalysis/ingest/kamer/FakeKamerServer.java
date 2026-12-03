package com.blomict.elasticanalysis.ingest.kamer;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.UncheckedIOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.URISyntaxException;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * A stand-in for the Kamer's SyncFeed on the loopback interface. It serves the pages in {@code
 * src/test/resources/kamer} with {@code {base}} replaced by its own address, and a small file for
 * each document: real PDF and Word files from {@code src/test/resources/kamer/files}.
 */
public final class FakeKamerServer implements AutoCloseable {

  /** A live PDF without a text layer, like a scan; page 2 publishes a second version with text. */
  public static final String A = "a240f7ba-aa29-449f-8277-ec31cb1ee0d6";

  /** The file name of the second version of A. */
  public static final String A_V2 = A + "-v2";

  /** A live Word document; page 2 repeats it unchanged and then deletes it. */
  public static final String B = "9778ce1d-38f5-4386-b123-babcad3d8947";

  /** Deleted on page 1, never collected. */
  public static final String X = "a4518fe5-5174-44ba-ab1d-d3c3ea14b7ac";

  /** Live, but the feed gives no file. */
  public static final String C = "c0000000-0000-4000-8000-00000000000c";

  /** Live, with a file over the 16 KB limit used in tests. */
  public static final String D = "d0000000-0000-4000-8000-00000000000d";

  /** Live on page 5, with no media type, title, subject or number. */
  public static final String E = "e0000000-0000-4000-8000-00000000000e";

  private static final String FEED = "/SyncFeed/2.0/Feed";
  private static final String RESOURCES = "/SyncFeed/2.0/Resources/";
  private static final Pattern SKIPTOKEN = Pattern.compile("skiptoken=(\\d+)");
  private static final Map<String, byte[]> FILES =
      Map.of(
          A, fixture("a-v1.pdf"),
          A_V2, fixture("a-v2.pdf"),
          B, fixture("b.docx"),
          D, filled(32 * 1024),
          E, ascii("fixture: a document the feed says little about"));

  private final HttpServer server;
  private final URI base;

  private FakeKamerServer(HttpServer server, URI base) {
    this.server = server;
    this.base = base;
  }

  /**
   * Starts a server on a free loopback port.
   *
   * @return the running server
   * @throws IOException if no port can be opened
   */
  public static FakeKamerServer start() throws IOException {
    HttpServer server =
        HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
    InetSocketAddress address = server.getAddress();
    URI base;
    try {
      base =
          new URI(
              "http",
              null,
              address.getAddress().getHostAddress(),
              address.getPort(),
              null,
              null,
              null);
    } catch (URISyntaxException e) {
      throw new IOException(e);
    }
    FakeKamerServer fake = new FakeKamerServer(server, base);
    server.createContext("/", fake::answer);
    server.start();
    return fake;
  }

  /**
   * Returns the URL of a feed page on this server.
   *
   * @param number the page, 1 to 5
   * @return its URL
   */
  public URI page(int number) {
    return URI.create(base + FEED + "?skiptoken=" + number + "&category=Document");
  }

  /**
   * Returns a fixture page with {@code {base}} replaced.
   *
   * @param number the page, 1 to 5
   * @param base the address to put in its links
   * @return the page's bytes
   */
  public static byte[] page(int number, URI base) {
    try (InputStream in =
        FakeKamerServer.class.getResourceAsStream("/kamer/page-" + number + ".xml")) {
      if (in == null) {
        throw new IllegalArgumentException("no fixture page " + number);
      }
      String template = new String(in.readAllBytes(), StandardCharsets.UTF_8);
      return template.replace("{base}", base.toString()).getBytes(StandardCharsets.UTF_8);
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
  }

  /**
   * Returns the bytes this server serves for a document file.
   *
   * @param name the file's name, such as {@link #A} or {@link #A_V2}
   * @return a copy of its bytes
   */
  public static byte[] file(String name) {
    byte[] bytes = FILES.get(name);
    if (bytes == null) {
      throw new IllegalArgumentException("no fixture file " + name);
    }
    return bytes.clone();
  }

  @Override
  public void close() {
    server.stop(0);
  }

  private void answer(HttpExchange exchange) throws IOException {
    try (exchange) {
      URI uri = exchange.getRequestURI();
      String path = uri.getPath();
      byte[] body = null;
      if (path.equals(FEED)) {
        Matcher token = SKIPTOKEN.matcher(String.valueOf(uri.getQuery()));
        if (token.find()) {
          int number = Integer.parseInt(token.group(1));
          body = number >= 1 && number <= 5 ? page(number, base) : null;
        }
      } else if (path.startsWith(RESOURCES)) {
        byte[] file = FILES.get(path.substring(RESOURCES.length()));
        body = file == null ? null : file.clone();
      }
      if (body == null) {
        exchange.sendResponseHeaders(404, -1);
        return;
      }
      exchange.sendResponseHeaders(200, body.length);
      try (OutputStream out = exchange.getResponseBody()) {
        out.write(body);
      }
    }
  }

  /**
   * Reads a fixture file.
   *
   * @param name its name in {@code src/test/resources/kamer/files}
   * @return its bytes
   */
  public static byte[] fixture(String name) {
    try (InputStream in = FakeKamerServer.class.getResourceAsStream("/kamer/files/" + name)) {
      if (in == null) {
        throw new IllegalArgumentException("no fixture file " + name);
      }
      return in.readAllBytes();
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
  }

  private static byte[] ascii(String text) {
    return text.getBytes(StandardCharsets.US_ASCII);
  }

  private static byte[] filled(int length) {
    byte[] bytes = new byte[length];
    Arrays.fill(bytes, (byte) 'x');
    return bytes;
  }
}
