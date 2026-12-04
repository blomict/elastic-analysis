package com.blomict.elasticanalysis.security;

import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationConverter;
import org.springframework.security.web.SecurityFilterChain;

/**
 * The API's access rules. Every request needs a valid access token from the configured issuer,
 * except the health checks; each endpoint answers one role only, and anything not listed is denied.
 * The API is stateless: no sessions and no cookies, so no CSRF tokens either.
 */
@Configuration(proxyBeanMethods = false)
@ConditionalOnWebApplication(type = ConditionalOnWebApplication.Type.SERVLET)
class SecurityConfiguration {

  /** The rules, in one filter chain for the whole application. */
  @Bean
  SecurityFilterChain api(HttpSecurity http) throws Exception {
    JwtAuthenticationConverter tokens = new JwtAuthenticationConverter();
    tokens.setJwtGrantedAuthoritiesConverter(new KeycloakRealmRoles());
    http.authorizeHttpRequests(requests ->
            requests
                // Health, liveness and readiness, for Kubernetes probes; no details are shown.
                .requestMatchers(HttpMethod.GET, "/actuator/health", "/actuator/health/**")
                .permitAll()
                // Error responses are rendered by a second dispatch to /error; without this an
                // authorised request that ends in 404 would be answered with 403.
                .requestMatchers("/error")
                .permitAll()
                .requestMatchers(HttpMethod.GET, "/api/search")
                .hasRole(Roles.ANALYST)
                .requestMatchers(HttpMethod.POST, "/api/ingest/*", "/api/extract/backfill")
                .hasRole(Roles.OPERATOR)
                .requestMatchers(HttpMethod.POST, "/api/cases", "/api/cases/*/close")
                .hasRole(Roles.COORDINATOR)
                .requestMatchers(HttpMethod.GET, "/api/cases")
                .hasAnyRole(Roles.COORDINATOR, Roles.OVERSEER)
                .requestMatchers(HttpMethod.GET, "/api/audit/searches")
                .hasRole(Roles.OVERSEER)
                .anyRequest()
                .denyAll())
        .oauth2ResourceServer(server -> server.jwt(jwt -> jwt.jwtAuthenticationConverter(tokens)))
        .sessionManagement(
            sessions -> sessions.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
        .csrf(AbstractHttpConfigurer::disable);
    return http.build();
  }
}
