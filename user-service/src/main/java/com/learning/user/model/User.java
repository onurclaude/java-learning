package com.learning.user.model;

import java.util.UUID;

public record User(
        UUID id,
        String username,
        String email,
        String displayName
) {
}
