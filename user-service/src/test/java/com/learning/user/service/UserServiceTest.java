package com.learning.user.service;

import com.learning.user.client.KeycloakClient;
import com.learning.user.dto.RegisterRequest;
import com.learning.user.repository.UserRepository;
import com.learning.user.repository.UserRepository.DeletionClaim;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.web.server.ResponseStatusException;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class UserServiceTest {

    private UserRepository users;
    private KeycloakClient keycloak;
    private UserService service;
    private final UUID id = UUID.randomUUID();
    private final DeletionClaim claim = new DeletionClaim(id, UUID.randomUUID());
    private final RegisterRequest request = new RegisterRequest(
            "learner2", "learner2@example.invalid", "Lab", "User", "LocalPassword123!"
    );

    @BeforeEach
    void setUp() {
        users = mock(UserRepository.class);
        keycloak = mock(KeycloakClient.class);
        service = new UserService(users, keycloak);
        when(users.claimDeletion(id)).thenReturn(Optional.of(claim));
        when(users.completeDeletion(claim)).thenReturn(true);
    }

    @Test
    void registrationLinksKeycloakIdentityToLocalProfile() {
        when(keycloak.create(request)).thenReturn(id);

        var result = service.register(request);

        assertEquals(id, result.id());
        assertEquals("Lab User", result.displayName());
        verify(users).insert(any());
        verify(keycloak, never()).delete(any());
    }

    @Test
    void failedLocalInsertCompensatesRemoteIdentity() {
        when(keycloak.create(request)).thenReturn(id);
        doThrow(new DataIntegrityViolationException("test failure")).when(users).insert(any());
        when(users.find(id)).thenReturn(Optional.empty());

        var error = assertThrows(ResponseStatusException.class, () -> service.register(request));

        assertEquals(503, error.getStatusCode().value());
        verify(keycloak).delete(id);
    }

    @Test
    void ambiguousDatabaseOutcomeDoesNotDeleteIdentity() {
        when(keycloak.create(request)).thenReturn(id);
        doThrow(new DataIntegrityViolationException("test failure")).when(users).insert(any());
        when(users.find(id)).thenThrow(new DataIntegrityViolationException("test unavailable"));

        assertThrows(ResponseStatusException.class, () -> service.register(request));

        verify(keycloak, never()).delete(any());
    }

    @Test
    void deletionFailurePersistsRetry() {
        doThrow(new ResponseStatusException(org.springframework.http.HttpStatus.SERVICE_UNAVAILABLE))
                .when(keycloak).delete(id);
        var error = assertThrows(ResponseStatusException.class, () -> service.delete(id));
        assertEquals(503, error.getStatusCode().value());
        verify(users).claimDeletion(id);
        verify(users).retryDeletion(claim);
        verify(users, never()).completeDeletion(claim);
    }

    @Test
    void deletionRemovesIdentityAndProfile() {
        service.delete(id);

        var order = org.mockito.Mockito.inOrder(keycloak, users);
        order.verify(users).claimDeletion(id);
        order.verify(keycloak).delete(id);
        order.verify(users).completeDeletion(claim);
    }
}
