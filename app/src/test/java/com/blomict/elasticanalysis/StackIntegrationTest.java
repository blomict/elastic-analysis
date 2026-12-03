package com.blomict.elasticanalysis;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import co.elastic.clients.elasticsearch.ElasticsearchClient;
import java.io.IOException;
import java.util.List;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.boot.testcontainers.service.connection.Ssl;
import org.springframework.jdbc.core.JdbcTemplate;
import org.testcontainers.elasticsearch.ElasticsearchContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;

/**
 * Runs the application against the same Elasticsearch and PostgreSQL versions as compose.yaml.
 * Elasticsearch keeps its default security: a password and TLS with its own certificate authority.
 */
@Tag("docker")
@Testcontainers(disabledWithoutDocker = true)
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.NONE)
class StackIntegrationTest {

  @Container @ServiceConnection @Ssl
  static final ElasticsearchContainer ELASTICSEARCH =
      new ElasticsearchContainer(
          DockerImageName.parse("docker.elastic.co/elasticsearch/elasticsearch:9.5.7"));

  @Container @ServiceConnection
  static final PostgreSQLContainer POSTGRES =
      new PostgreSQLContainer(DockerImageName.parse("postgres:18.7"));

  @Autowired private ElasticsearchClient elasticsearch;
  @Autowired private JdbcTemplate jdbc;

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
    assertTrue(tables.containsAll(List.of("document", "ingest_cursor")), () -> "tables: " + tables);
  }
}
