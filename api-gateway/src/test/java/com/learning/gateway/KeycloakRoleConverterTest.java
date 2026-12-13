package com.learning.gateway;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.oauth2.jwt.Jwt;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class KeycloakRoleConverterTest {

    private final KeycloakRoleConverter converter = new KeycloakRoleConverter();

    @Test
    void mapsOnlyApplicationRealmRoles() {
        var jwt = token("lab-cli", Map.of("roles", List.of("USER", "ADMIN", "offline_access", "USER")));

        var authorities = converter.convert(jwt).stream().map(GrantedAuthority::getAuthority).toList();

        assertEquals(List.of("ROLE_USER", "ROLE_ADMIN"), authorities);
    }

    @Test
    void rejectsServiceAccountRoles() {
        var jwt = token("user-service-admin", Map.of("roles", List.of("USER", "ADMIN")));

        assertTrue(converter.convert(jwt).isEmpty());
    }

    @Test
    void missingOrMalformedRoleClaimsGrantNothing() {
        assertTrue(converter.convert(token("lab-cli", Map.of())).isEmpty());
        assertTrue(converter.convert(token("lab-cli", Map.of("roles", "ADMIN"))).isEmpty());
    }

    private Jwt token(String client, Map<String, Object> realmAccess) {
        return Jwt.withTokenValue("test-token")
                .header("alg", "RS256")
                .claim("sub", "test-user")
                .claim("azp", client)
                .claim("realm_access", realmAccess)
                .build();
    }
}
