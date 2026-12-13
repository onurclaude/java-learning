package com.learning.user.service;

import com.learning.user.client.KeycloakClient;
import com.learning.user.dto.LoginRequest;
import com.learning.user.dto.RegisterRequest;
import com.learning.user.dto.TokenResponse;
import com.learning.user.dto.UserResponse;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.web.server.ResponseStatusException;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class AuthServiceTest {

    private UserService users;
    private KeycloakClient keycloak;
    private AuthService service;
    private final RegisterRequest request = new RegisterRequest(
            "demo", "demo@example.invalid", "Lab", "User", "LocalPassword123!"
    );
    private final UserResponse user = new UserResponse(
            UUID.randomUUID(), "demo", "demo@example.invalid", "Lab User"
    );
    private final TokenResponse tokens = new TokenResponse("access", "refresh", 300, 1800, "Bearer");

    @BeforeEach
    void setUp() {
        users = mock(UserService.class);
        keycloak = mock(KeycloakClient.class);
        JwtDecoder decoder = mock(JwtDecoder.class);
        Jwt jwt = Jwt.withTokenValue("access").header("alg", "RS256").subject(user.id().toString()).build();
        org.mockito.Mockito.lenient().when(decoder.decode("access")).thenReturn(jwt);
        service = new AuthService(users, keycloak, decoder);
    }

    @Test
    void registrationReturnsProfileAndTokens() {
        when(users.register(request)).thenReturn(user);
        when(keycloak.login(request.username(), request.password())).thenReturn(tokens);

        var result = service.register(request);

        assertEquals(user.id(), result.id());
        assertEquals(tokens.accessToken(), result.accessToken());
        assertEquals(tokens.refreshToken(), result.refreshToken());
    }

    @Test
    void tokenFailureDoesNotDeleteRegisteredAccount() {
        when(users.register(request)).thenReturn(user);
        when(keycloak.login(request.username(), request.password()))
                .thenThrow(new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE));

        var error = assertThrows(ResponseStatusException.class, () -> service.register(request));

        assertEquals(503, error.getStatusCode().value());
        verify(users, never()).delete(any());
        verify(keycloak, never()).delete(any());
    }

    @Test
    void loginDelegatesToKeycloak() {
        when(keycloak.login("demo", "password")).thenReturn(tokens);

        assertEquals(tokens, service.login(new LoginRequest("demo", "password")));
    }

    @Test
    void refreshDelegatesToKeycloak() {
        when(keycloak.refresh("refresh")).thenReturn(tokens);

        assertEquals(tokens, service.refresh("refresh"));
    }

    @Test
    void invalidCredentialsRemainUnauthorized() {
        when(keycloak.login("demo", "wrong")).thenThrow(new ResponseStatusException(HttpStatus.UNAUTHORIZED));

        var error = assertThrows(
                ResponseStatusException.class,
                () -> service.login(new LoginRequest("demo", "wrong"))
        );

        assertEquals(401, error.getStatusCode().value());
    }
}
