package com.learning.order.client;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.github.tomakehurst.wiremock.WireMockServer;
import feign.Feign;
import feign.FeignException;
import feign.Request;
import feign.Retryer;
import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import io.github.resilience4j.circuitbreaker.CircuitBreakerConfig;
import io.github.resilience4j.circuitbreaker.CircuitBreakerRegistry;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.cloud.openfeign.support.SpringMvcContract;
import org.springframework.web.server.ResponseStatusException;

import static com.github.tomakehurst.wiremock.client.WireMock.*;
import static com.github.tomakehurst.wiremock.core.WireMockConfiguration.wireMockConfig;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class ProductClientServiceTest {

    private WireMockServer server;
    private CircuitBreakerRegistry registry;
    private ProductClientService service;

    @BeforeEach
    void setUp() {
        server = new WireMockServer(wireMockConfig().dynamicPort());
        server.start();
        ObjectMapper json = new ObjectMapper();
        ProductClient client = Feign.builder()
                .contract(new SpringMvcContract())
                .decoder((response, type) -> json.readValue(response.body().asInputStream(), json.constructType(type)))
                .options(new Request.Options(1, TimeUnit.SECONDS, 500, TimeUnit.MILLISECONDS, true))
                .retryer(Retryer.NEVER_RETRY)
                .target(ProductClient.class, server.baseUrl());
        var config = CircuitBreakerConfig.custom()
                .slidingWindowSize(10)
                .minimumNumberOfCalls(5)
                .failureRateThreshold(50)
                .ignoreExceptions(FeignException.NotFound.class)
                .build();
        registry = CircuitBreakerRegistry.of(config);
        service = new ProductClientService(client, registry);
    }

    @AfterEach
    void stop() {
        server.stop();
    }

    @Test
    void forwardsBearerAndReadsCatalog() {
        server.stubFor(get(urlEqualTo("/internal/products/1"))
                .withHeader("Authorization", equalTo("Bearer test"))
                .willReturn(okJson("{\"id\":1,\"name\":\"Mouse\",\"priceCents\":200}")));
        assertEquals(200, service.get(1, "test").priceCents());
    }

    @Test
    void downstreamFailureOpensCircuit() {
        server.stubFor(get(urlEqualTo("/internal/products/1")).willReturn(aResponse().withStatus(503)));
        for (int i = 0; i < 6; i++) {
            var error = assertThrows(ResponseStatusException.class, () -> service.get(1, "test"));
            assertEquals(503, error.getStatusCode().value());
        }
        assertEquals(CircuitBreaker.State.OPEN, registry.circuitBreaker("product").getState());
        server.verify(5, getRequestedFor(urlEqualTo("/internal/products/1")));
    }

    @Test
    void missingProductDoesNotOpenCircuit() {
        server.stubFor(get(urlEqualTo("/internal/products/1")).willReturn(aResponse().withStatus(404)));
        for (int i = 0; i < 6; i++) {
            var error = assertThrows(ResponseStatusException.class, () -> service.get(1, "test"));
            assertEquals(404, error.getStatusCode().value());
        }
        assertEquals(CircuitBreaker.State.CLOSED, registry.circuitBreaker("product").getState());
    }

    @Test
    void slowDownstreamReturnsServiceUnavailable() {
        server.stubFor(get(urlEqualTo("/internal/products/1")).willReturn(
                okJson("{\"id\":1,\"name\":\"Mouse\",\"priceCents\":200}").withFixedDelay(1500)));
        var error = assertThrows(ResponseStatusException.class, () -> service.get(1, "test"));
        assertEquals(503, error.getStatusCode().value());
    }
}
