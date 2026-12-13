package com.learning.product;

import com.learning.product.repository.ProductRepository;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.*;
import org.flywaydb.core.Flyway;

import java.util.concurrent.*;
import java.util.stream.IntStream;

import static org.junit.jupiter.api.Assertions.*;

@Testcontainers(disabledWithoutDocker = true)
class InventoryTest {
    @Container
    static PostgreSQLContainer<?> pg = new PostgreSQLContainer<>("postgres:16-alpine");

    @Test
    void concurrentReservationsCannotOversell() throws Exception {
        var ds = new DriverManagerDataSource(pg.getJdbcUrl(), pg.getUsername(), pg.getPassword());
        Flyway.configure().dataSource(ds).load().migrate();
        var inventory = new ProductRepository(new JdbcTemplate(ds));
        try (var pool = Executors.newFixedThreadPool(12)) {
            var results = pool.invokeAll(
                    IntStream.range(0, 30).<Callable<Boolean>>mapToObj(i -> () -> inventory.reserve(1, 1)).toList());
            int success = 0;
            for (var future : results) if (future.get()) success++;
            assertEquals(10, success);
            assertEquals(0, inventory.stock(1).orElseThrow());
        }
    }
}
