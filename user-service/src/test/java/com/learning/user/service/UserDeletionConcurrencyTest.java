package com.learning.user.service;

import com.learning.user.client.KeycloakClient;
import com.learning.user.model.User;
import com.learning.user.repository.UserRepository;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

@Testcontainers(disabledWithoutDocker = true)
class UserDeletionConcurrencyTest {

    @Container
    static PostgreSQLContainer<?> pg = new PostgreSQLContainer<>("postgres:16-alpine");

    private static JdbcTemplate db;

    @BeforeAll
    static void migrate() {
        var source = new DriverManagerDataSource(pg.getJdbcUrl(), pg.getUsername(), pg.getPassword());
        Flyway.configure().dataSource(source).load().migrate();
        db = new JdbcTemplate(source);
    }

    @Test
    void requestAndTwoRetryWorkersCannotDeleteSameIdentityConcurrently() throws Exception {
        var requestRepository = new UserRepository(db);
        var retryRepository = new UserRepository(db);
        var keycloak = mock(KeycloakClient.class);
        var request = new UserService(requestRepository, keycloak);
        var retry = new UserService(retryRepository, keycloak);
        var secondRetry = new UserService(new UserRepository(db), keycloak);
        UUID id = UUID.randomUUID();
        requestRepository.insert(new User(id, "owner", "owner@example.invalid", "Owner"));

        var entered = new CountDownLatch(1);
        var release = new CountDownLatch(1);
        doAnswer(invocation -> {
            entered.countDown();
            assertTrue(release.await(10, TimeUnit.SECONDS));
            return null;
        }).when(keycloak).delete(id);

        try (var pool = Executors.newFixedThreadPool(3)) {
            var deleting = pool.submit(() -> request.delete(id));
            try {
                assertTrue(entered.await(5, TimeUnit.SECONDS));
                var workerA = pool.submit(retry::retryDeletions);
                var workerB = pool.submit(secondRetry::retryDeletions);
                workerA.get(5, TimeUnit.SECONDS);
                workerB.get(5, TimeUnit.SECONDS);
                verify(keycloak, times(1)).delete(id);
                assertTrue(requestRepository.deletionRequested(id));
                assertFalse(requestRepository.deletionCompleted(id));
            } finally {
                release.countDown();
            }
            deleting.get(5, TimeUnit.SECONDS);
        }
        assertTrue(requestRepository.deletionCompleted(id));
        assertTrue(requestRepository.find(id).isEmpty());
        request.delete(id);
        verify(keycloak, times(1)).delete(id);
    }

    @Test
    void expiredClaimCanBeRecoveredButOldClaimCannotFinish() {
        var repository = new UserRepository(db);
        UUID id = UUID.randomUUID();
        repository.insert(new User(id, "recovery", "recovery@example.invalid", "Recovery"));
        var old = repository.claimDeletion(id).orElseThrow();
        db.update("update user_deletions set lease_until=now()-interval '1 second' where id=?", id);
        var replacement = repository.claimPendingDeletion().orElseThrow();
        assertEquals(id, replacement.id());
        assertFalse(repository.completeDeletion(old));
        assertTrue(repository.find(id).isPresent());
        assertTrue(repository.completeDeletion(replacement));
        assertTrue(repository.find(id).isEmpty());
    }
}
