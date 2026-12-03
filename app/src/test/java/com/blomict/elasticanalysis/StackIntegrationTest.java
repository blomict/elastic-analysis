package com.blomict.elasticanalysis;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import co.elastic.clients.elasticsearch.ElasticsearchClient;
import com.blomict.elasticanalysis.ingest.IngestReport;
import com.blomict.elasticanalysis.ingest.kamer.FakeKamerServer;
import com.blomict.elasticanalysis.provenance.ContentHash;
import com.blomict.elasticanalysis.search.IndexedDocument;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.List;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.boot.testcontainers.service.connection.Ssl;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.elasticsearch.ElasticsearchContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;
import tools.jackson.databind.json.JsonMapper;

/**
 * Runs the application against the same Elasticsearch and PostgreSQL versions as compose.yaml, and
 * against a stand-in for the Kamer's SyncFeed. Elasticsearch keeps its default security: a password
 * and TLS with its own certificate authority.
 */
@Tag("docker")
@Testcontainers(disabledWithoutDocker = true)
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class StackIntegrationTest {

  @Container @ServiceConnection @Ssl
  static final ElasticsearchContainer ELASTICSEARCH =
      new ElasticsearchContainer(
          DockerImageName.parse("docker.elastic.co/elasticsearch/elasticsearch:9.5.7"));

  @Container @ServiceConnection
  static final PostgreSQLContainer POSTGRES =
      new PostgreSQLContainer(DockerImageName.parse("postgres:18.7"));

  static final FakeKamerServer KAMER = startKamer();

  private static final JsonMapper JSON = new JsonMapper();
  private static final HttpClient HTTP = HttpClient.newHttpClient();

  @Autowired private ElasticsearchClient elasticsearch;
  @Autowired private JdbcTemplate jdbc;
  @LocalServerPort private int port;

  private static FakeKamerServer startKamer() {
    try {
      return FakeKamerServer.start();
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
  }

  @DynamicPropertySource
  static void kamer(DynamicPropertyRegistry registry) {
    registry.add("elastic-analysis.kamer.start-url", () -> KAMER.page(1).toString());
    registry.add("elastic-analysis.kamer.request-interval", () -> "0s");
    registry.add("elastic-analysis.kamer.max-file-size", () -> "1KB");
  }

  @AfterAll
  static void stopKamer() {
    KAMER.close();
  }

  @Test
  void elasticsearchAnswersOverTlsWithThePinnedVersion() throws IOException {
    assertEquals("9.5.7", elasticsearch.info().version().number());
  }

  @Test
  void flywayCreatesTheSchema() {
    // Spring declares that a row value may be null, so the list type says so too.
    List<@Nullable String> tables =
        jdbc.queryForList(
            "SELECT table_name FROM information_schema.tables WHERE table_schema = 'public'",
            String.class);
    assertTrue(
        tables.containsAll(List.of("document", "document_content", "ingest_cursor")),
        () -> "tables: " + tables);
  }

  @Test
  void collectsTheKamerFeedKeepsProvenanceAndMakesItSearchable() throws Exception {
    // Page 1: A and B stored; X was never collected; C has no file and D is too large.
    assertEquals(
        new IngestReport("tweedekamer", 1, 2, 0, 0, 2, false),
        ingest("/api/ingest/tweedekamer?batches=1"));
    // Page 2: B unchanged, a new version of A, then B withdrawn. The feed is caught up.
    assertEquals(
        new IngestReport("tweedekamer", 1, 1, 1, 1, 0, true),
        ingest("/api/ingest/tweedekamer?batches=5"));
    // Page 3 is empty: the run resumes from the stored cursor and finds nothing new.
    assertEquals(
        new IngestReport("tweedekamer", 1, 0, 0, 0, 0, true), ingest("/api/ingest/tweedekamer"));
    assertEquals(404, post("/api/ingest/nosuchsource").statusCode());

    IndexedDocument[] hits = search("Luisterlijn");
    assertEquals(1, hits.length, "only the newest version of A is indexed");
    assertEquals(FakeKamerServer.A, hits[0].sourceId());
    assertEquals("Convocatie petitieaanbieding Luisterlijn", hits[0].title());
    assertEquals(
        ContentHash.of(FakeKamerServer.file(FakeKamerServer.A_V2)).hex(), hits[0].contentHash());
    assertEquals(0, search("omroepen").length, "B was withdrawn, so it left the index");

    assertEquals(3, count("SELECT count(*) FROM document"), "A, its new version, and B");
    assertEquals(1, count("SELECT count(*) FROM document WHERE withdrawn_at IS NOT NULL"));
    assertEquals(
        0,
        count(
            """
            SELECT count(*) FROM document d JOIN document_content c USING (content_hash)
            WHERE encode(sha256(c.bytes), 'hex') <> d.content_hash\
            """),
        "every stored hash matches the bytes it names");
    assertEquals(
        KAMER.page(3).toString(),
        jdbc.queryForObject(
            "SELECT position FROM ingest_cursor WHERE source = 'tweedekamer'", String.class));
  }

  private IngestReport ingest(String path) throws IOException, InterruptedException {
    HttpResponse<String> response = post(path);
    assertEquals(200, response.statusCode(), response::body);
    return JSON.readValue(response.body(), IngestReport.class);
  }

  private HttpResponse<String> post(String path) throws IOException, InterruptedException {
    return HTTP.send(
        HttpRequest.newBuilder(local(path)).POST(HttpRequest.BodyPublishers.noBody()).build(),
        HttpResponse.BodyHandlers.ofString());
  }

  private IndexedDocument[] search(String words) throws IOException, InterruptedException {
    HttpResponse<String> response =
        HTTP.send(
            HttpRequest.newBuilder(local("/api/search?q=" + words)).GET().build(),
            HttpResponse.BodyHandlers.ofString());
    assertEquals(200, response.statusCode(), response::body);
    return JSON.readValue(response.body(), IndexedDocument[].class);
  }

  private URI local(String path) {
    return URI.create("http://localhost:" + port + path);
  }

  private int count(String sql) {
    Integer count = jdbc.queryForObject(sql, Integer.class);
    return count == null ? -1 : count;
  }
}
