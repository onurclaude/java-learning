package com.learning.user.config;

import java.time.Duration;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

@Configuration
public class KeycloakConfig {

    @Bean
    RestClient keycloakRestClient(RestClient.Builder builder, @Value("${keycloak.base-url}") String baseUrl) {
        var factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(Duration.ofSeconds(2));
        factory.setReadTimeout(Duration.ofSeconds(4));

        return builder.baseUrl(baseUrl)
                .requestFactory(factory)
                .build();
    }
}
