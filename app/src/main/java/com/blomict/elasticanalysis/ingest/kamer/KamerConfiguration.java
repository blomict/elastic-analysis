package com.blomict.elasticanalysis.ingest.kamer;

import com.blomict.elasticanalysis.ingest.PoliteHttpClient;
import java.net.http.HttpClient;
import java.time.Duration;
import java.time.InstantSource;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** Wires the Tweede Kamer plug-in. */
@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(KamerProperties.class)
class KamerConfiguration {

  private static final Duration CONNECT_TIMEOUT = Duration.ofSeconds(30);

  /**
   * The HTTP client for the Kamer. It does not follow redirects, so every URL it fetches has been
   * checked against the configured host first.
   */
  @Bean
  PoliteHttpClient kamerHttpClient(KamerProperties properties) {
    HttpClient http =
        HttpClient.newBuilder()
            .connectTimeout(CONNECT_TIMEOUT)
            .followRedirects(HttpClient.Redirect.NEVER)
            .build();
    return new PoliteHttpClient(
        http,
        properties.userAgent(),
        properties.requestInterval(),
        properties.maxAttempts(),
        properties.initialBackoff(),
        InstantSource.system(),
        Thread::sleep);
  }
}
