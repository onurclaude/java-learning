package com.learning.user.client;

import com.learning.user.dto.RegisterRequest;
import com.learning.user.dto.TokenResponse;
import java.net.URI;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;
import org.springframework.web.server.ResponseStatusException;

@Component
public class KeycloakClient {

    private static final Logger log = LoggerFactory.getLogger(KeycloakClient.class);

    private final RestClient http;
    private final String realm;
    private final String clientId;
    private final String clientSecret;
    private final String loginClientId;
    private String cachedAdminToken;
    private Instant adminTokenExpiresAt = Instant.EPOCH;

    public KeycloakClient(
            RestClient keycloakRestClient,
            @Value("${keycloak.realm}") String realm,
            @Value("${keycloak.client-id}") String clientId,
            @Value("${keycloak.client-secret}") String clientSecret,
            @Value("${keycloak.login-client-id}") String loginClientId
    ) {
        this.http = keycloakRestClient;
        this.realm = realm;
        this.clientId = clientId;
        this.clientSecret = clientSecret;
        this.loginClientId = loginClientId;
    }

    public UUID create(RegisterRequest request) {
        String token = adminToken();
        Map<String, Object> body = Map.of(
                "username", request.username(),
                "email", request.email(),
                "firstName", request.firstName(),
                "lastName", request.lastName(),
                "enabled", true,
                "emailVerified", false,
                "credentials", List.of(Map.of("type", "password", "value", request.password(), "temporary", false))
        );

        try {
            URI location = http.post()
                    .uri("/admin/realms/{realm}/users", realm)
                    .headers(headers -> headers.setBearerAuth(token))
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(body)
                    .retrieve()
                    .toBodilessEntity()
                    .getHeaders()
                    .getLocation();
            if (location == null) {
                throw unavailable();
            }

            String path = location.getPath();
            return UUID.fromString(path.substring(path.lastIndexOf('/') + 1));
        } catch (RestClientResponseException ex) {
            if (ex.getStatusCode().value() == 409) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "Username or email already exists");
            }
            if (ex.getStatusCode().value() == 400) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Keycloak rejected registration");
            }
            throw unavailable();
        } catch (RestClientException | IllegalArgumentException ex) {
            throw unavailable();
        }
    }

    public Identity find(UUID id) {
        String token = adminToken();
        try {
            Identity identity = http.get()
                    .uri("/admin/realms/{realm}/users/{id}", realm, id)
                    .headers(headers -> headers.setBearerAuth(token))
                    .retrieve()
                    .body(Identity.class);
            if (identity == null || !identity.enabled()) {
                throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "User is not active");
            }
            return identity;
        } catch (RestClientResponseException ex) {
            if (ex.getStatusCode().value() == 404) {
                throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "User no longer exists");
            }
            throw unavailable();
        } catch (RestClientException ex) {
            throw unavailable();
        }
    }

    public void delete(UUID id) {
        String token = adminToken();
        try {
            http.delete()
                    .uri("/admin/realms/{realm}/users/{id}", realm, id)
                    .headers(headers -> headers.setBearerAuth(token))
                    .retrieve()
                    .toBodilessEntity();
        } catch (RestClientResponseException ex) {
            if (ex.getStatusCode().value() != 404) {
                log.warn("Keycloak deletion failed for userId={}, status={}", id, ex.getStatusCode().value());
                throw unavailable();
            }
        } catch (RestClientException ex) {
            log.warn("Keycloak deletion transport failure for userId={}, type={}", id, ex.getClass().getSimpleName());
            throw unavailable();
        }
    }

    public TokenResponse login(String username, String password) {
        var fields = new LinkedMultiValueMap<String, String>();
        fields.add("grant_type", "password");
        fields.add("client_id", loginClientId);
        fields.add("scope", "openid");
        fields.add("username", username);
        fields.add("password", password);

        return userToken(fields);
    }

    public TokenResponse refresh(String refreshToken) {
        var fields = new LinkedMultiValueMap<String, String>();
        fields.add("grant_type", "refresh_token");
        fields.add("client_id", loginClientId);
        fields.add("refresh_token", refreshToken);

        return userToken(fields);
    }

    private TokenResponse userToken(LinkedMultiValueMap<String, String> fields) {
        try {
            TokenResponse response = http.post()
                    .uri("/realms/{realm}/protocol/openid-connect/token", realm)
                    .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                    .body(fields)
                    .retrieve()
                    .body(TokenResponse.class);
            if (response == null || response.accessToken() == null || response.refreshToken() == null) {
                throw unavailable();
            }
            return response;
        } catch (RestClientResponseException ex) {
            int status = ex.getStatusCode().value();
            if (status == 400 || status == 401) {
                throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Invalid credentials or refresh token");
            }
            if (status == 429) {
                throw new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS, "Too many authentication attempts");
            }
            throw unavailable();
        } catch (RestClientException ex) {
            throw unavailable();
        }
    }

    private synchronized String adminToken() {
        if (cachedAdminToken != null && Instant.now().isBefore(adminTokenExpiresAt)) {
            return cachedAdminToken;
        }
        var fields = new LinkedMultiValueMap<String, String>();
        fields.add("grant_type", "client_credentials");
        fields.add("client_id", clientId);
        fields.add("client_secret", clientSecret);

        try {
            Map<String, Object> response = http.post()
                    .uri("/realms/{realm}/protocol/openid-connect/token", realm)
                    .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                    .body(fields)
                    .retrieve()
                    .body(new ParameterizedTypeReference<Map<String, Object>>() {
                    });
            if (response == null || !(response.get("access_token") instanceof String token)) {
                throw unavailable();
            }
            long expires = response.get("expires_in") instanceof Number n ? n.longValue() : 0;
            cachedAdminToken = token;
            adminTokenExpiresAt = Instant.now().plusSeconds(Math.max(0, expires - 10));
            return token;
        } catch (RestClientException ex) {
            throw unavailable();
        }
    }

    private ResponseStatusException unavailable() {
        return new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Identity service unavailable");
    }

    public record Identity(
            String username,
            String email,
            String firstName,
            String lastName,
            boolean enabled
    ) {
    }
}
