package com.learning.user.service;

import com.learning.user.client.KeycloakClient;
import com.learning.user.dto.RegisterRequest;
import com.learning.user.dto.UserResponse;
import com.learning.user.model.User;
import com.learning.user.repository.UserRepository;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataAccessException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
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
                keycloak.delete(id);
            } catch (RuntimeException compensationFailure) {
                log.error("Registration compensation failed for userId={}; reconciliation required", id);
            }
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Registration could not be saved");
        }
        return response(user);
    }

    public UserResponse me(UUID id) {
        // Checking Keycloak also prevents a deleted or disabled identity with a stale JWT from recreating a profile.
        KeycloakClient.Identity identity = keycloak.find(id);
        User user = users.find(id).orElseGet(() -> {
            // Native Keycloak registration and the existing learner account are linked on first use.
            String displayName = (identity.firstName() + " " + identity.lastName()).trim();
            User profile = new User(id, identity.username(), identity.email(), displayName);
            users.insert(profile);
            return users.find(id).orElseThrow();
        });

        return response(user);
    }

    public UserResponse update(UUID id, String displayName) {
        me(id);
        users.updateDisplayName(id, displayName.trim());
        return response(users.find(id).orElseThrow());
    }

    public void delete(UUID id) {
        // Delete the identity first. A retry is safe when Keycloak already removed it.
        keycloak.delete(id);
        users.delete(id);
    }

    private UserResponse response(User user) {
        return new UserResponse(user.id(), user.username(), user.email(), user.displayName());
    }
}
