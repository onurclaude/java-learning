package com.learning.user.dto;

import com.fasterxml.jackson.annotation.JsonProperty;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record RefreshTokenRequest(
        @JsonProperty(value = "refresh_token", access = JsonProperty.Access.WRITE_ONLY)
        @NotBlank @Size(max = 16384) String refreshToken
) {

    @Override
    public String toString() {
        return "RefreshTokenRequest[REDACTED]";
    }
}
