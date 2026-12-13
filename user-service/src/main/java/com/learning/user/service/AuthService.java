package com.learning.user.service;

import com.learning.user.client.KeycloakClient;
import com.learning.user.dto.LoginRequest;
import com.learning.user.dto.RegisterRequest;
import com.learning.user.dto.RegistrationResponse;
import com.learning.user.dto.TokenResponse;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtException;
import org.springframework.web.server.ResponseStatusException;

@Service
public class AuthService {

    private static final Logger log = LoggerFactory.getLogger(AuthService.class);

    private final UserService users;
    private final KeycloakClient keycloak;
    private final JwtDecoder jwtDecoder;

    public AuthService(UserService users, KeycloakClient keycloak, JwtDecoder jwtDecoder) {
        this.users = users;
        this.keycloak = keycloak;
        this.jwtDecoder = jwtDecoder;
    }

    public RegistrationResponse register(RegisterRequest request) {
        var user = users.register(request);

        try {
            var tokens = keycloak.login(request.username(), request.password());
            return RegistrationResponse.from(user, tokens);
        } catch (ResponseStatusException ex) {
            // Registration already committed in both systems. Do not delete a valid account on token failure.
            log.warn("Account created but token issuance failed for userId={}", user.id());
            throw new ResponseStatusException(
                    HttpStatus.SERVICE_UNAVAILABLE,
                    "Account created; retry login"
            );
        }
    }

    public TokenResponse login(LoginRequest request) {
        return checkAccount(keycloak.login(request.username(), request.password()));
    }

    public TokenResponse refresh(String refreshToken) {
        return checkAccount(keycloak.refresh(refreshToken));
    }

    private TokenResponse checkAccount(TokenResponse tokens) {
        UUID id;
        try {
            id = UUID.fromString(jwtDecoder.decode(tokens.accessToken()).getSubject());
        } catch (JwtException | IllegalArgumentException | NullPointerException ex) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Invalid identity provider response");
        }
        users.ensureNotDeleted(id);
        return tokens;
    }
}
