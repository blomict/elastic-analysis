package com.blomict.elasticanalysis;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertNotNull;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;

@SpringBootTest
class ElasticAnalysisApplicationTest {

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
              "--spring.main.web-application-type=none", "--spring.main.banner-mode=off"
            }));
  }
}
