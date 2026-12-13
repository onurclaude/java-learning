package com.learning.gateway;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Primary;
import org.springframework.security.config.annotation.web.reactive.EnableWebFluxSecurity;
import org.springframework.security.config.web.server.ServerHttpSecurity;
import org.springframework.security.web.server.SecurityWebFilterChain;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationConverter;
import org.springframework.security.oauth2.server.resource.authentication.ReactiveJwtAuthenticationConverterAdapter;
import org.springframework.cloud.gateway.filter.GlobalFilter;
import org.springframework.cloud.gateway.filter.GatewayFilterChain;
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
        var converter = new JwtAuthenticationConverter();
        converter.setJwtGrantedAuthoritiesConverter(new KeycloakRoleConverter());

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
                        .pathMatchers(HttpMethod.PUT, "/api/products/**")
                        .hasRole("ADMIN")
                        .pathMatchers("/api/users/**", "/api/orders/**", "/api/products/**", "/api/payments/**")
                        .hasAnyRole("USER", "ADMIN")
                        .anyExchange()
                        .denyAll())
                .oauth2ResourceServer(o -> o.jwt(jwt -> jwt.jwtAuthenticationConverter(
                        new ReactiveJwtAuthenticationConverterAdapter(converter))))
                .build();
    }

    @Bean
    @Primary
    KeyResolver userKeyResolver() {
        return exchange -> exchange.getPrincipal().map(java.security.Principal::getName).defaultIfEmpty("anonymous");
    }

    @Bean
    KeyResolver authIpKeyResolver() {
        // Do not trust an arbitrary client-supplied X-Forwarded-For header.
        return exchange -> Mono.justOrEmpty(exchange.getRequest().getRemoteAddress())
                .map(address -> address.getAddress().getHostAddress());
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
