package com.learning.gateway;

import org.springframework.context.annotation.*;
import org.springframework.security.config.annotation.web.reactive.EnableWebFluxSecurity;
import org.springframework.security.config.web.server.ServerHttpSecurity;
import org.springframework.security.web.server.SecurityWebFilterChain;
import org.springframework.security.config.Customizer;
import org.springframework.cloud.gateway.filter.*;
import org.springframework.cloud.gateway.filter.ratelimit.KeyResolver;
import org.springframework.core.Ordered;
import org.springframework.http.HttpMethod;
import reactor.core.publisher.Mono;

import java.util.UUID;

@Configuration
@EnableWebFluxSecurity
public class GatewayConfig {
    @Bean
    SecurityWebFilterChain security(ServerHttpSecurity http) {
        return http.csrf(ServerHttpSecurity.CsrfSpec::disable)
                .authorizeExchange(e -> e.pathMatchers(
                                HttpMethod.POST, "/api/users/register", "/api/users/login", "/api/users/refresh"
                        )
                        .permitAll()
                        .pathMatchers("/actuator/health/**", "/actuator/prometheus")
                        .permitAll()
                        // Swagger sayfası ve API tarifleri (yalnızca yerel öğrenme ortamı)
                        .pathMatchers("/swagger-ui.html", "/swagger-ui/**", "/webjars/**", "/v3/api-docs/**")
                        .permitAll()
                        .anyExchange()
                        .authenticated())
                .oauth2ResourceServer(o -> o.jwt(Customizer.withDefaults())).build();
    }

    @Bean
    KeyResolver userKeyResolver() {
        return exchange -> exchange.getPrincipal().map(java.security.Principal::getName).defaultIfEmpty("anonymous");
    }

    @Bean
    GlobalFilter correlationFilter() {
        return new CorrelationFilter();
    }

    static class CorrelationFilter implements GlobalFilter, Ordered {
        public int getOrder() {
            return -10;
        }

        public Mono<Void> filter(org.springframework.web.server.ServerWebExchange exchange, GatewayFilterChain chain) {
            String supplied = exchange.getRequest().getHeaders().getFirst("X-Correlation-ID");
            String id = supplied != null && supplied.matches("[A-Za-z0-9._-]{1,128}") ?
                    supplied :
                    UUID.randomUUID().toString();
            exchange.getResponse().getHeaders().set("X-Correlation-ID", id);
            return chain.filter(exchange.mutate().request(r -> r.headers(h -> h.set("X-Correlation-ID", id))).build());
        }
    }
}
