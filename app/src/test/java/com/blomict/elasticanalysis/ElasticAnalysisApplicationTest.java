package com.blomict.elasticanalysis;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertNotNull;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;

/**
 * Starts the application without its services: connections to PostgreSQL and Elasticsearch are
 * opened lazily, so the context starts as long as nothing queries them. StackIntegrationTest covers
 * the real services.
 */
@SpringBootTest(
    properties = {
      ElasticAnalysisApplicationTest.UNUSED_DATABASE,
      ElasticAnalysisApplicationTest.NO_MIGRATIONS
    })
class ElasticAnalysisApplicationTest {

  static final String UNUSED_DATABASE =
      "spring.datasource.url=jdbc:postgresql://localhost:1/unused";
  static final String NO_MIGRATIONS = "spring.flyway.enabled=false";

  @Autowired private ApplicationContext context;

  @Test
  void contextStarts() {
    assertNotNull(context.getBean(ElasticAnalysisApplication.class));
  }

  @Test
  void mainStartsTheApplication() {
    // No web server, so nothing is left listening after the test.
    assertDoesNotThrow(() ->
        ElasticAnalysisApplication.main(
            new String[] {
              "--spring.main.web-application-type=none",
              "--spring.main.banner-mode=off",
              "--" + UNUSED_DATABASE,
              "--" + NO_MIGRATIONS
            }));
  }
}
