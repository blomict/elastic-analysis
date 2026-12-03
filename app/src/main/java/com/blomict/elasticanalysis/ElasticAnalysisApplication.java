package com.blomict.elasticanalysis;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/** Starts the elastic-analysis application. */
@SpringBootApplication
public class ElasticAnalysisApplication {

  /**
   * Starts the application.
   *
   * @param args command-line arguments, passed to Spring Boot
   */
  public static void main(String[] args) {
    SpringApplication.run(ElasticAnalysisApplication.class, args);
  }
}
