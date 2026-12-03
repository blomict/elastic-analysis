package com.blomict.elasticanalysis;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import co.elastic.clients.elasticsearch.ElasticsearchClient;
import co.elastic.clients.elasticsearch.indices.resolve_index.ResolveIndexItem;
import com.blomict.elasticanalysis.extract.BackfillReport;
import com.blomict.elasticanalysis.ingest.IngestReport;
import com.blomict.elasticanalysis.ingest.kamer.FakeKamerServer;
import com.blomict.elasticanalysis.provenance.ContentHash;
import com.blomict.elasticanalysis.search.DocumentIndex;
import com.blomict.elasticanalysis.search.IndexedDocument;
import com.blomict.elasticanalysis.search.SearchHit;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.List;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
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

  private static final String A_V2_HASH =
      ContentHash.of(FakeKamerServer.file(FakeKamerServer.A_V2)).hex();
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
    registry.add("elastic-analysis.kamer.max-file-size", () -> "16KB");
  }

  @AfterAll
  static void stopKamer() {
    KAMER.close();
  }

  /** Every test starts from an empty database and no indices; the index template stays. */
  @BeforeEach
  void startFromNothing() throws IOException {
    jdbc.execute("TRUNCATE document_text, document, document_content, ingest_cursor");
    // Elasticsearch refuses to delete by wildcard, so the monthly indices are named one by one.
    List<String> indices =
        elasticsearch
            .indices()
            .resolveIndex(request -> request.name(DocumentIndex.PREFIX + "*"))
            .indices()
            .stream()
            .map(ResolveIndexItem::name)
            .toList();
    if (!indices.isEmpty()) {
      elasticsearch.indices().delete(request -> request.index(indices));
    }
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
        tables.containsAll(
            List.of("document", "document_content", "document_text", "ingest_cursor")),
        () -> "tables: " + tables);
  }

  @Test
  void collectsTheKamerFeedKeepsProvenanceAndMakesItSearchable() throws Exception {
    // Page 1: A (a scan without text) and B stored; X was never collected; C has no file and D is
    // too large.
    assertEquals(
        new IngestReport("tweedekamer", 1, 2, 0, 0, 2, false),
        ingest("/api/ingest/tweedekamer?batches=1"));
    // Page 2: B unchanged, a new version of A with text, then B withdrawn. The feed is caught up.
    assertEquals(
        new IngestReport("tweedekamer", 1, 1, 1, 1, 0, true),
        ingest("/api/ingest/tweedekamer?batches=5"));
    // Page 3 is empty: the run resumes from the stored cursor and finds nothing new.
    assertEquals(
        new IngestReport("tweedekamer", 1, 0, 0, 0, 0, true), ingest("/api/ingest/tweedekamer"));
    assertEquals(404, post("/api/ingest/nosuchsource").statusCode());

    SearchHit[] hits = search("Luisterlijn");
    assertEquals(1, hits.length, "only the newest version of A is indexed");
    IndexedDocument a = hits[0].document();
    assertEquals(FakeKamerServer.A, a.sourceId());
    assertEquals("Convocatie petitieaanbieding Luisterlijn", a.title());
    assertEquals(A_V2_HASH, a.contentHash());
    assertNull(a.text(), "search results leave the full text out");
    assertFoundInText("hoorzitting");
    assertEquals(0, search("omroepen").length, "B was withdrawn, so it left the index");

    assertEquals(3, count("SELECT count(*) FROM document"), "A, its new version, and B");
    assertEquals(1, count("SELECT count(*) FROM document WHERE withdrawn_at IS NOT NULL"));
    assertEquals(0, count("SELECT count(*) FROM document WHERE indexed_at IS NULL"));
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
    assertTextProvenance();
  }

  @Test
  void aRunThatStoppedBeforeIndexingIsRepairedByTheNextRun() throws Exception {
    collectEverything();
    // As if the application stopped after storing A's new version but before indexing it.
    jdbc.update("UPDATE document SET indexed_at = NULL WHERE content_hash = ?", A_V2_HASH);
    elasticsearch.deleteByQuery(request ->
        request
            .index(DocumentIndex.PREFIX + "*")
            .query(query -> query.term(term -> term.field("contentHash").value(A_V2_HASH)))
            .refresh(true));
    jdbc.update("UPDATE ingest_cursor SET position = ?", KAMER.page(2).toString());
    assertEquals(0, search("hoorzitting").length);

    // Page 2 again: B comes back and is withdrawn again, and A's new version is indexed now.
    assertEquals(
        new IngestReport("tweedekamer", 1, 2, 0, 1, 0, true), ingest("/api/ingest/tweedekamer"));
    assertFoundInText("hoorzitting");
    assertEquals(0, search("omroepen").length);
    assertEquals(3, count("SELECT count(*) FROM document"), "nothing was stored twice");
  }

  @Test
  void backfillGivesStoredOriginalsTheirTextWithoutDownloadingThemAgain() throws Exception {
    collectEverything();
    // As if the originals were collected before text extraction existed.
    jdbc.update("DELETE FROM document_text");
    elasticsearch.updateByQuery(request ->
        request
            .index(DocumentIndex.PREFIX + "*")
            .query(query -> query.matchAll(all -> all))
            .script(script -> script.source(src -> src.scriptString("ctx._source.remove('text')")))
            .refresh(true));
    assertEquals(0, search("hoorzitting").length);

    // Oldest first: A's first version, a scan without text.
    assertEquals(new BackfillReport(1, 0, 1), backfill("?limit=1"));
    assertEquals(new BackfillReport(2, 2, 0), backfill("?limit=50"));
    assertEquals(new BackfillReport(0, 0, 0), backfill(""));
    assertFoundInText("hoorzitting");
    assertTextProvenance();

    // A reading that timed out, perhaps only because the machine was busy, is tried again.
    jdbc.update(
        """
        UPDATE document_text
        SET status = 'TIMED_OUT', text = '', text_hash = encode(sha256(''::bytea), 'hex')
        WHERE content_hash = ?\
        """,
        A_V2_HASH);
    assertEquals(new BackfillReport(1, 1, 0), backfill(""));
    assertTextProvenance();

    // A fresh index object adds the text field to the monthly indices that already exist.
    new DocumentIndex(elasticsearch).addText("0".repeat(64), "matches no document");
    assertFoundInText("hoorzitting");
  }

  /** Collects all three pages: A's two versions and B, which ends up withdrawn. */
  private void collectEverything() throws IOException, InterruptedException {
    ingest("/api/ingest/tweedekamer?batches=5");
    assertEquals(3, count("SELECT count(*) FROM document"));
  }

  private void assertFoundInText(String word) throws IOException, InterruptedException {
    SearchHit[] hits = search(word);
    assertEquals(1, hits.length, () -> word + " should match only the text of A's new version");
    assertEquals(A_V2_HASH, hits[0].document().contentHash());
    assertTrue(
        hits[0].highlights().getFirst().contains("<em>" + word + "</em>"),
        () -> "highlights: " + hits[0].highlights());
  }

  /** Every original has its text, with the text's own hash and the extractor's name. */
  private void assertTextProvenance() {
    assertEquals(
        List.of("EMPTY", "EXTRACTED", "EXTRACTED"),
        jdbc.queryForList("SELECT status FROM document_text ORDER BY status", String.class));
    assertEquals(
        0,
        count(
            """
            SELECT count(*) FROM document_text
            WHERE encode(sha256(convert_to(text, 'UTF8')), 'hex') <> text_hash
               OR extractor NOT LIKE 'Apache Tika %'\
            """),
        "every text hash matches its text and names its extractor");
  }

  private IngestReport ingest(String path) throws IOException, InterruptedException {
    HttpResponse<String> response = post(path);
    assertEquals(200, response.statusCode(), response::body);
    return JSON.readValue(response.body(), IngestReport.class);
  }

  private BackfillReport backfill(String query) throws IOException, InterruptedException {
    HttpResponse<String> response = post("/api/extract/backfill" + query);
    assertEquals(200, response.statusCode(), response::body);
    return JSON.readValue(response.body(), BackfillReport.class);
  }

  private HttpResponse<String> post(String path) throws IOException, InterruptedException {
    return HTTP.send(
        HttpRequest.newBuilder(local(path)).POST(HttpRequest.BodyPublishers.noBody()).build(),
        HttpResponse.BodyHandlers.ofString());
  }

  private SearchHit[] search(String words) throws IOException, InterruptedException {
    HttpResponse<String> response =
        HTTP.send(
            HttpRequest.newBuilder(local("/api/search?q=" + words)).GET().build(),
            HttpResponse.BodyHandlers.ofString());
    assertEquals(200, response.statusCode(), response::body);
    return JSON.readValue(response.body(), SearchHit[].class);
  }

  private URI local(String path) {
    return URI.create("http://localhost:" + port + path);
  }

  private int count(String sql) {
    Integer count = jdbc.queryForObject(sql, Integer.class);
    return count == null ? -1 : count;
  }
}
