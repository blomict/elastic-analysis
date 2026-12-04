package com.blomict.elasticanalysis;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import co.elastic.clients.elasticsearch.ElasticsearchClient;
import co.elastic.clients.elasticsearch.indices.resolve_index.ResolveIndexItem;
import com.blomict.elasticanalysis.cases.InvestigationCase;
import com.blomict.elasticanalysis.extract.BackfillReport;
import com.blomict.elasticanalysis.ingest.IngestReport;
import com.blomict.elasticanalysis.ingest.kamer.FakeKamerServer;
import com.blomict.elasticanalysis.provenance.ContentHash;
import com.blomict.elasticanalysis.search.DocumentIndex;
import com.blomict.elasticanalysis.search.IndexedDocument;
import com.blomict.elasticanalysis.search.SearchHit;
import com.blomict.elasticanalysis.search.SearchLogEntry;
import com.blomict.elasticanalysis.security.Roles;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.NoSuchAlgorithmException;
import java.security.interfaces.RSAPrivateKey;
import java.security.interfaces.RSAPublicKey;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.boot.testcontainers.service.connection.Ssl;
import org.springframework.context.annotation.Bean;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.oauth2.jose.jws.SignatureAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;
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
 * and TLS with its own certificate authority. Access tokens are signed with a key made for the test
 * run, in the shape Keycloak gives them.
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
  private static final KeyPair SIGNING_KEY = rsaKeyPair();
  private static final String ANALYST = token("analyst", Roles.ANALYST);
  private static final String OPERATOR = token("operator", Roles.OPERATOR);
  private static final String OVERSEER = token("overseer", Roles.OVERSEER);
  private static final String COORDINATOR = token("coordinator", Roles.COORDINATOR);
  private static final String PURPOSE = "Check that searching stays within its case.";

  /** A case the analyst belongs to, opened afresh for every test. */
  private UUID caseId = new UUID(0, 0);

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

  private static KeyPair rsaKeyPair() {
    try {
      KeyPairGenerator generator = KeyPairGenerator.getInstance("RSA");
      generator.initialize(2048);
      return generator.generateKeyPair();
    } catch (NoSuchAlgorithmException e) {
      throw new IllegalStateException(e);
    }
  }

  /** Signs an access token like Keycloak's: a subject, a username and realm roles. */
  private static String token(String username, String... roles) {
    JwtEncoder encoder =
        NimbusJwtEncoder.withKeyPair(
                (RSAPublicKey) SIGNING_KEY.getPublic(), (RSAPrivateKey) SIGNING_KEY.getPrivate())
            .build();
    Instant now = Instant.now();
    JwtClaimsSet claims =
        JwtClaimsSet.builder()
            .subject("id-of-" + username)
            .claim("preferred_username", username)
            .claim("realm_access", Map.of("roles", List.of(roles)))
            .issuedAt(now)
            .expiresAt(now.plusSeconds(3600))
            .build();
    return encoder
        .encode(JwtEncoderParameters.from(JwsHeader.with(SignatureAlgorithm.RS256).build(), claims))
        .getTokenValue();
  }

  /** Accepts the tokens this test signs, in place of the Keycloak issuer. */
  @TestConfiguration(proxyBeanMethods = false)
  static class TestTokens {

    @Bean
    JwtDecoder jwtDecoder() {
      return NimbusJwtDecoder.withPublicKey((RSAPublicKey) SIGNING_KEY.getPublic()).build();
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
    // Cases and the search log are kept for good, so each test opens its own case.
    caseId = openCase(List.of("analyst"));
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
            List.of(
                "document", "document_content", "document_text", "ingest_cursor", "search_log")),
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

  @Test
  void eachEndpointAnswersOneRoleOnly() throws Exception {
    String search = "/api/search?q=x&case=" + caseId;
    assertEquals(200, send("GET", "/actuator/health", null).statusCode(), "health is public");
    assertEquals(200, send("GET", "/actuator/health/liveness", null).statusCode());
    assertEquals(200, send("GET", "/actuator/health/readiness", null).statusCode());
    assertEquals(401, send("GET", search, null).statusCode(), "no token");
    assertEquals(401, send("GET", search, "not-a-token").statusCode());
    assertEquals(401, send("GET", search, token("nobody") + "x").statusCode());
    assertEquals(403, send("GET", search, token("nobody")).statusCode(), "no role");

    assertEquals(403, send("GET", search, OPERATOR).statusCode());
    assertEquals(403, send("GET", search, OVERSEER).statusCode());
    assertEquals(403, send("GET", search, COORDINATOR).statusCode());
    assertEquals(403, send("POST", "/api/ingest/tweedekamer", ANALYST).statusCode());
    assertEquals(403, send("POST", "/api/extract/backfill", OVERSEER).statusCode());
    assertEquals(403, send("GET", "/api/audit/searches", ANALYST).statusCode());
    assertEquals(403, send("GET", "/api/audit/searches", OPERATOR).statusCode());
    assertEquals(403, send("GET", "/api/audit/searches", COORDINATOR).statusCode());
    assertEquals(403, send("GET", "/api/cases", ANALYST).statusCode());
    assertEquals(403, send("POST", "/api/cases", ANALYST).statusCode());
    assertEquals(403, send("POST", "/api/cases", OVERSEER).statusCode());
    assertEquals(403, send("POST", "/api/cases/" + caseId + "/close", ANALYST).statusCode());
    assertEquals(403, send("DELETE", "/api/search", ANALYST).statusCode(), "not listed");

    assertEquals(200, send("GET", search, ANALYST).statusCode());
    assertEquals(200, send("GET", "/api/audit/searches", OVERSEER).statusCode());
    assertEquals(200, send("GET", "/api/cases", OVERSEER).statusCode());
    assertEquals(200, send("GET", "/api/cases", COORDINATOR).statusCode());
  }

  @Test
  void searchingIsBoundToAnOpenCaseTheAnalystBelongsTo() throws Exception {
    UUID othersCase = openCase(List.of("someone-else"));
    UUID closedCase = openCase(List.of("analyst"));
    assertEquals(
        200, send("POST", "/api/cases/" + closedCase + "/close", COORDINATOR).statusCode());
    UUID expiredCase = UUID.randomUUID();
    jdbc.update(
        """
        INSERT INTO investigation_case
            (id, reference, title, purpose, opened_by, opened_at, closes_at)
        VALUES (?, ?, 'Expired', ?, 'test', now() - INTERVAL '2 days', now() - INTERVAL '1 day')\
        """,
        expiredCase,
        "EXPIRED-" + expiredCase,
        PURPOSE);
    jdbc.update("INSERT INTO case_member (case_id, username) VALUES (?, 'analyst')", expiredCase);
    UUID noCase = UUID.randomUUID();

    assertEquals(200, searchIn(caseId).statusCode());
    assertEquals(403, searchIn(othersCase).statusCode(), "not a member");
    assertEquals(403, searchIn(closedCase).statusCode(), "closed early");
    assertEquals(403, searchIn(expiredCase).statusCode(), "past its end");
    assertEquals(403, searchIn(noCase).statusCode(), "no such case");
    assertEquals(400, send("GET", "/api/search?q=x", ANALYST).statusCode(), "no case named");
    assertEquals(400, send("GET", "/api/search?q=x&case=nonsense", ANALYST).statusCode());

    // The overseer sees each refusal with its reason; the analyst only saw 403.
    HttpResponse<String> response = send("GET", "/api/audit/searches?limit=5", OVERSEER);
    assertEquals(200, response.statusCode(), response::body);
    SearchLogEntry[] log = JSON.readValue(response.body(), SearchLogEntry[].class);
    assertRefused(log[0], null, "there is no case " + noCase);
    assertRefused(log[1], expiredCase, "case EXPIRED-" + expiredCase + " is closed");
    assertRefused(log[2], closedCase, " is closed");
    assertRefused(log[3], othersCase, "analyst is not a member of case ");
    assertEquals(caseId, log[4].caseId());
    assertNull(log[4].refusal());
    assertEquals(Integer.valueOf(0), log[4].resultCount());

    assertEquals(
        409, send("POST", "/api/cases/" + closedCase + "/close", COORDINATOR).statusCode());
    assertEquals(404, send("POST", "/api/cases/" + noCase + "/close", COORDINATOR).statusCode());
  }

  @Test
  void casesAreCheckedAndCannotBeRewritten() throws Exception {
    HttpResponse<String> tooShort =
        sendJson(
            "POST",
            "/api/cases",
            COORDINATOR,
            caseRequest("SHORT-1", "Because.", List.of("analyst")));
    assertEquals(400, tooShort.statusCode());
    assertTrue(tooShort.body().contains("purpose must be at least 20 characters"), tooShort::body);

    String reference = "DUPLICATE-" + UUID.randomUUID();
    assertEquals(
        201,
        sendJson(
                "POST",
                "/api/cases",
                COORDINATOR,
                caseRequest(reference, PURPOSE, List.of("analyst")))
            .statusCode());
    HttpResponse<String> duplicate =
        sendJson(
            "POST", "/api/cases", COORDINATOR, caseRequest(reference, PURPOSE, List.of("analyst")));
    assertEquals(409, duplicate.statusCode());
    assertTrue(duplicate.body().contains("is in use"), duplicate::body);

    HttpResponse<String> listed = send("GET", "/api/cases", OVERSEER);
    InvestigationCase ours =
        List.of(JSON.readValue(listed.body(), InvestigationCase[].class)).stream()
            .filter(investigation -> investigation.id().equals(caseId))
            .findFirst()
            .orElseThrow();
    assertEquals(PURPOSE, ours.purpose());
    assertEquals(List.of("analyst"), ours.members());
    assertEquals("id-of-coordinator", ours.openedBy());
    assertEquals(ours.openedAt().plusDays(30), ours.closesAt());

    assertThrows(
        DataAccessException.class,
        () -> jdbc.update("UPDATE investigation_case SET purpose = 'other' WHERE id = ?", caseId));
    assertThrows(
        DataAccessException.class,
        () -> jdbc.update("DELETE FROM investigation_case WHERE id = ?", caseId));
    assertThrows(
        DataAccessException.class,
        () -> jdbc.update("DELETE FROM case_member WHERE case_id = ?", caseId));
    assertThrows(
        DataAccessException.class,
        () ->
            jdbc.update(
                "INSERT INTO case_member (case_id, username) VALUES (?, 'x')", UUID.randomUUID()));
  }

  @Test
  void everySearchIsLoggedAndTheLogCannotBeChanged() throws Exception {
    collectEverything();
    assertEquals(1, search("hoorzitting").length);

    HttpResponse<String> response = send("GET", "/api/audit/searches?limit=1", OVERSEER);
    assertEquals(200, response.statusCode(), response::body);
    SearchLogEntry entry = JSON.readValue(response.body(), SearchLogEntry[].class)[0];
    assertEquals("hoorzitting", entry.query());
    assertEquals(caseId, entry.caseId());
    assertNull(entry.refusal());
    assertEquals("id-of-analyst", entry.subject());
    assertEquals("analyst", entry.username());
    assertEquals(Integer.valueOf(1), entry.resultCount());
    assertNotNull(entry.finishedAt());

    assertThrows(DataAccessException.class, () -> jdbc.update("DELETE FROM search_log"));
    assertThrows(DataAccessException.class, () -> jdbc.execute("TRUNCATE search_log"));
    assertThrows(
        DataAccessException.class,
        () ->
            jdbc.update("UPDATE search_log SET query = 'something else' WHERE id = ?", entry.id()));
    assertThrows(
        DataAccessException.class,
        () -> jdbc.update("UPDATE search_log SET result_count = 0 WHERE id = ?", entry.id()),
        "a completed entry stays as it is");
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

  /** Posts as an operator, who runs collection and extraction. */
  private HttpResponse<String> post(String path) throws IOException, InterruptedException {
    return send("POST", path, OPERATOR);
  }

  /** Searches as an analyst, in the test's case. */
  private SearchHit[] search(String words) throws IOException, InterruptedException {
    HttpResponse<String> response =
        send("GET", "/api/search?q=" + words + "&case=" + caseId, ANALYST);
    assertEquals(200, response.statusCode(), response::body);
    return JSON.readValue(response.body(), SearchHit[].class);
  }

  private HttpResponse<String> searchIn(UUID investigation)
      throws IOException, InterruptedException {
    return send("GET", "/api/search?q=hoorzitting&case=" + investigation, ANALYST);
  }

  private static void assertRefused(
      SearchLogEntry entry, @Nullable UUID expectedCase, String reason) {
    assertEquals(expectedCase, entry.caseId());
    assertEquals("hoorzitting", entry.query());
    assertNull(entry.resultCount());
    assertNull(entry.finishedAt());
    String refusal = entry.refusal();
    assertNotNull(refusal);
    assertTrue(refusal.contains(reason), refusal);
  }

  private static Map<String, Object> caseRequest(
      String reference, String purpose, List<String> members) {
    return Map.of(
        "reference", reference,
        "title", "Test case",
        "purpose", purpose,
        "members", members,
        "durationDays", 30);
  }

  /** Opens a case as the coordinator, with a fresh reference. */
  private UUID openCase(List<String> members) {
    try {
      HttpResponse<String> response =
          sendJson(
              "POST",
              "/api/cases",
              COORDINATOR,
              caseRequest("TEST-" + UUID.randomUUID(), PURPOSE, members));
      assertEquals(201, response.statusCode(), response::body);
      return JSON.readValue(response.body(), InvestigationCase.class).id();
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
      throw new IllegalStateException(e);
    }
  }

  private HttpResponse<String> send(String method, String path, @Nullable String token)
      throws IOException, InterruptedException {
    return send(method, path, token, HttpRequest.BodyPublishers.noBody(), null);
  }

  private HttpResponse<String> sendJson(
      String method, String path, String token, Map<String, Object> body)
      throws IOException, InterruptedException {
    return send(
        method,
        path,
        token,
        HttpRequest.BodyPublishers.ofString(JSON.writeValueAsString(body)),
        "application/json");
  }

  private HttpResponse<String> send(
      String method,
      String path,
      @Nullable String token,
      HttpRequest.BodyPublisher body,
      @Nullable String contentType)
      throws IOException, InterruptedException {
    HttpRequest.Builder request = HttpRequest.newBuilder(local(path)).method(method, body);
    if (token != null) {
      request.header("Authorization", "Bearer " + token);
    }
    if (contentType != null) {
      request.header("Content-Type", contentType);
    }
    return HTTP.send(request.build(), HttpResponse.BodyHandlers.ofString());
  }

  private URI local(String path) {
    return URI.create("http://localhost:" + port + path);
  }

  private int count(String sql) {
    Integer count = jdbc.queryForObject(sql, Integer.class);
    return count == null ? -1 : count;
  }
}
