package com.learning.jpalab;

import com.learning.jpalab.dto.LibraryDtos.*;
import com.learning.jpalab.service.CatalogService;
import com.learning.jpalab.service.LoanService;
import com.learning.jpalab.service.MemberService;
import jakarta.persistence.EntityManagerFactory;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.hibernate.SessionFactory;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import static org.junit.jupiter.api.Assertions.*;

@Testcontainers(disabledWithoutDocker = true)
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class LibraryIntegrationTest {

    @Container
    static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:16-alpine")
            .withDatabaseName("jpalab")
            .withUsername("lab")
            .withPassword("lab");

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", postgres::getJdbcUrl);
        registry.add("spring.datasource.username", postgres::getUsername);
        registry.add("spring.datasource.password", postgres::getPassword);
        registry.add("spring.jpa.properties.hibernate.generate_statistics", () -> true);
    }

    @Autowired
    CatalogService catalog;
    @Autowired
    MemberService members;
    @Autowired
    LoanService loans;
    @Autowired
    TransactionTemplate transactions;
    @Autowired
    EntityManagerFactory emf;
    @Autowired
    JdbcTemplate db;
    @Autowired
    TestRestTemplate http;

    @Test
    void pagedBooksFetchAuthorsAndPublisherWithoutNPlusOne() {
        var statistics = emf.unwrap(SessionFactory.class).getStatistics();
        statistics.clear();

        var page = catalog.books(0, 20);

        assertEquals(20, page.content().size());
        assertTrue(page.totalElements() >= 100);
        assertEquals(1L, page.content().getFirst().id());
        assertTrue(page.content().stream().allMatch(book -> book.authors().size() == 2));
        assertEquals(3L, statistics.getPrepareStatementCount());
    }

    @Test
    void rollbackRestoresStockAndRemovesLoan() {
        var book = newBook(2);
        transactions.executeWithoutResult(status -> {
            loans.borrow(new CreateLoan(1L, book.id()));
            status.setRollbackOnly();
        });

        assertEquals(2, catalog.book(book.id()).availableCopies());
        assertEquals(0L, db.queryForObject(
                "select count(*) from loans where book_id = ?", Long.class, book.id()));
    }

    @Test
    void borrowAndReturnAreAtomicAndReturnIsIdempotent() {
        var book = newBook(2);

        var loan = loans.borrow(new CreateLoan(1L, book.id()));
        assertEquals(1, catalog.book(book.id()).availableCopies());
        assertThrows(ResponseStatusException.class, () -> loans.borrow(new CreateLoan(1L, book.id())));
        assertNotNull(loans.returnBook(loan.id()).returnedAt());
        loans.returnBook(loan.id());

        assertEquals(2, catalog.book(book.id()).availableCopies());
    }

    @Test
    void concurrentBorrowingCannotOversellLastCopy() throws Exception {
        var book = newBook(1);
        var start = new CountDownLatch(1);
        try (var pool = Executors.newFixedThreadPool(2)) {
            var first = pool.submit(() -> tryBorrow(start, 1L, book.id()));
            var second = pool.submit(() -> tryBorrow(start, 2L, book.id()));
            start.countDown();

            assertEquals(1, first.get(15, TimeUnit.SECONDS) + second.get(15, TimeUnit.SECONDS));
        }

        assertEquals(0, catalog.book(book.id()).availableCopies());
        assertEquals(1L, db.queryForObject(
                "select count(*) from loans where book_id = ? and returned_at is null", Long.class, book.id()));
    }

    @Test
    void memberProfileCascadeAndDirtyCheckingPersist() {
        var created = members.createMember(new CreateMember(
                "Test member", UUID.randomUUID() + "@example.invalid", "555000", "Address"));

        members.updateProfile(created.id(), new UpdateProfile("555111", "New address"));

        assertEquals("555111", members.member(created.id()).phone());
        assertEquals("New address", members.member(created.id()).address());
    }

    @Test
    void httpEndpointsValidateAndReturnData() {
        var books = http.getForEntity("/api/library/books?size=5", String.class);
        assertEquals(HttpStatus.OK, books.getStatusCode());
        assertTrue(books.getBody().contains("authors"));

        var missing = http.getForEntity("/api/library/books/99999999", String.class);
        assertEquals(HttpStatus.NOT_FOUND, missing.getStatusCode());

        var bad = http.postForEntity("/api/library/loans", new CreateLoan(-1L, 1L), String.class);
        assertEquals(HttpStatus.BAD_REQUEST, bad.getStatusCode());
    }

    private BookResponse newBook(int copies) {
        return catalog.createBook(new CreateBook(
                "Test book", UUID.randomUUID().toString().substring(0, 20), 1L, Set.of(1L, 2L), copies));
    }

    private int tryBorrow(CountDownLatch start, Long memberId, Long bookId) throws InterruptedException {
        assertTrue(start.await(5, TimeUnit.SECONDS));
        try {
            loans.borrow(new CreateLoan(memberId, bookId));
            return 1;
        } catch (ResponseStatusException ex) {
            assertEquals(HttpStatus.CONFLICT, ex.getStatusCode());
            return 0;
        }
    }
}
