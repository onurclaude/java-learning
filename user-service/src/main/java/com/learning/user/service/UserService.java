package com.learning.user.service;

import com.learning.user.client.KeycloakClient;
import com.learning.user.dto.RegisterRequest;
import com.learning.user.dto.UserResponse;
import com.learning.user.model.User;
import com.learning.user.repository.UserRepository;
import com.learning.user.repository.UserRepository.DeletionClaim;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataAccessException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.web.server.ResponseStatusException;

@Service
public class UserService {

    private static final Logger log = LoggerFactory.getLogger(UserService.class);

    private final UserRepository users;
    private final KeycloakClient keycloak;

    public UserService(UserRepository users, KeycloakClient keycloak) {
        this.users = users;
        this.keycloak = keycloak;
    }

    public UserResponse register(RegisterRequest request) {
        // The remote identity is created outside any local database transaction.
        UUID id = keycloak.create(request);
        User user = new User(id, request.username(), request.email(), request.firstName() + " " + request.lastName());

        try {
            users.insert(user);
        } catch (DataAccessException ex) {
            // A timeout can be ambiguous. Check whether the local insert committed before compensation.
            try {
                var existing = users.find(id);
                if (existing.isPresent()) {
                    return response(existing.get());
                }
            } catch (DataAccessException checkFailure) {
                log.error("Registration outcome uncertain for userId={}; reconciliation required", id);
                throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Registration outcome uncertain");
            }
            try {
                delete(id);
            } catch (RuntimeException compensationFailure) {
                log.error("Registration compensation pending for userId={}; check deletion journal", id);
            }
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Registration could not be saved");
        }
        return response(user);
    }

    public UserResponse me(UUID id) {
        ensureNotDeleted(id);
        // Check current Keycloak identity status, including external disable/delete operations.
        KeycloakClient.Identity identity = keycloak.find(id);
        User user = users.find(id).orElseGet(() -> {
            // Native Keycloak registration and the existing learner account are linked on first use.
            String displayName = (identity.firstName() + " " + identity.lastName()).trim();
            User profile = new User(id, identity.username(), identity.email(), displayName);
            users.insert(profile);
            ensureNotDeleted(id);
            return users.find(id).orElseThrow();
        });

        ensureNotDeleted(id);
        return response(user);
    }

    public UserResponse update(UUID id, String displayName) {
        me(id);
        users.updateDisplayName(id, displayName.trim());
        return response(users.find(id).orElseThrow());
    }

    public void delete(UUID id) {
        var claimed = users.claimDeletion(id);
        if (claimed.isEmpty()) {
            if (users.deletionCompleted(id)) {
                return;
            }
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Account deletion pending");
        }

        try {
            completeDeletion(claimed.get());
        } catch (RuntimeException ex) {
            users.retryDeletion(claimed.get());
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Account deletion pending");
        }
    }

    public void ensureNotDeleted(UUID id) {
        if (users.deletionRequested(id)) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "User deleted or pending deletion");
        }
    }

    private void completeDeletion(DeletionClaim claim) {
        keycloak.delete(claim.id());
        if (!users.completeDeletion(claim)) {
            throw new IllegalStateException("Deletion claim no longer owned");
        }
    }

    @Scheduled(fixedDelay = 5000)
    public void retryDeletions() {
        for (int i = 0; i < 20; i++) {
            var claimed = users.claimPendingDeletion();
            if (claimed.isEmpty()) {
                break;
            }
            DeletionClaim claim = claimed.get();
            try {
                completeDeletion(claim);
            } catch (RuntimeException ex) {
                users.retryDeletion(claim);
                log.warn("Account deletion retry pending for userId={}", claim.id());
            }
        }
        users.removeDeletedProfiles();
    }

    private UserResponse response(User user) {
        return new UserResponse(user.id(), user.username(), user.email(), user.displayName());
    }
}
