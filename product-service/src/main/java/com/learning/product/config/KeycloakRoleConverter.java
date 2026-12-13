package com.learning.product.config;

import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.core.convert.converter.Converter;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.jwt.Jwt;

public class KeycloakRoleConverter implements Converter<Jwt, Collection<GrantedAuthority>> {

    private static final Set<String> APPLICATION_ROLES = Set.of("USER", "ADMIN");
    private static final Set<String> USER_CLIENTS = Set.of("lab-cli", "account-console");

    @Override
    public Collection<GrantedAuthority> convert(Jwt jwt) {
        // Administrative service-account tokens must not grant access to customer APIs.
        String client = jwt.getClaimAsString("azp");
        if (client == null || !USER_CLIENTS.contains(client)) {
            return List.of();
        }

        Object realmAccess = jwt.getClaims().get("realm_access");
        if (!(realmAccess instanceof Map<?, ?> access) || !(access.get("roles") instanceof Collection<?> roles)) {
            return List.of();
        }

        return roles.stream()
                .filter(role -> role instanceof String && APPLICATION_ROLES.contains(role))
                .map(role -> (GrantedAuthority) new SimpleGrantedAuthority("ROLE_" + role))
                .distinct()
                .toList();
    }
}
