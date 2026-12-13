package com.learning.user.service;

import com.learning.user.client.KeycloakClient;
import com.learning.user.dto.LoginRequest;
import com.learning.user.dto.RegisterRequest;
import com.learning.user.dto.RegistrationResponse;
import com.learning.user.dto.TokenResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

@Service
public class AuthService {

    private static final Logger log = LoggerFactory.getLogger(AuthService.class);

    private final UserService users;
    private final KeycloakClient keycloak;

    public AuthService(UserService users, KeycloakClient keycloak) {
        this.users = users;
        this.keycloak = keycloak;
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
        return keycloak.login(request.username(), request.password());
    }

    public TokenResponse refresh(String refreshToken) {
        return keycloak.refresh(refreshToken);
    }
}
