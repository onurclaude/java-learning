package com.learning.user.dto;

import com.fasterxml.jackson.annotation.JsonProperty;
import java.util.UUID;

public record RegistrationResponse(
        UUID id,
        String username,
        String email,
        String displayName,
        @JsonProperty("access_token") String accessToken,
        @JsonProperty("refresh_token") String refreshToken,
        @JsonProperty("expires_in") long expiresIn,
        @JsonProperty("refresh_expires_in") long refreshExpiresIn,
        @JsonProperty("token_type") String tokenType
) {

    public static RegistrationResponse from(UserResponse user, TokenResponse tokens) {
        return new RegistrationResponse(
                user.id(),
                user.username(),
                user.email(),
                user.displayName(),
                tokens.accessToken(),
                tokens.refreshToken(),
                tokens.expiresIn(),
                tokens.refreshExpiresIn(),
                tokens.tokenType()
        );
    }

    @Override
    public String toString() {
        return "RegistrationResponse[id=" + id + ", tokens=REDACTED]";
    }
}
