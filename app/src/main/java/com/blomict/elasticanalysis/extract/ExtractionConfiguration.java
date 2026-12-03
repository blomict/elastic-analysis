package com.blomict.elasticanalysis.extract;

import org.apache.tika.parser.AutoDetectParser;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** Wires text extraction. */
@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(ExtractionProperties.class)
class ExtractionConfiguration {

  /**
   * The extractor, with every Tika parser on the classpath (PDF and Office). Spring closes it on
   * shutdown.
   */
  @Bean
  TextExtractor textExtractor(ExtractionProperties properties) {
    return new TextExtractor(
        new AutoDetectParser(), properties.timeout(), properties.maxCharacters());
  }
}
