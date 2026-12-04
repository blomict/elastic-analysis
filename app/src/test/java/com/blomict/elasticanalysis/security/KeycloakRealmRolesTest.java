package com.blomict.elasticanalysis.security;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.jwt.Jwt;

class KeycloakRealmRolesTest {

  private final KeycloakRealmRoles roles = new KeycloakRealmRoles();

  private static Jwt token(Map<String, Object> claims) {
    return Jwt.withTokenValue("token")
        .header("alg", "RS256")
        .subject("someone")
        .claims(all -> all.putAll(claims))
        .build();
  }

  @Test
  void realmRolesBecomeSpringRoles() {
    Jwt jwt = token(Map.of("realm_access", Map.of("roles", List.of("analyst", "offline_access"))));

    assertEquals(
        List.<GrantedAuthority>of(
            new SimpleGrantedAuthority("ROLE_analyst"),
            new SimpleGrantedAuthority("ROLE_offline_access")),
        roles.convert(jwt));
  }

  @Test
  void aTokenWithoutRealmRolesGrantsNone() {
    assertEquals(List.of(), roles.convert(token(Map.of())));
    assertEquals(List.of(), roles.convert(token(Map.of("realm_access", Map.of()))));
    assertEquals(
        List.of(), roles.convert(token(Map.of("realm_access", Map.of("roles", "analyst")))));
  }
}
