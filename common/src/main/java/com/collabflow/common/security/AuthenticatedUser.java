package com.collabflow.common.security;

import java.util.UUID;

import com.collabflow.common.enums.PlatformRole;

public record AuthenticatedUser(UUID userId, String email, PlatformRole platformRole) {

    public AuthenticatedUser(UUID userId, String email) {
        this(userId, email, PlatformRole.USER);
    }
}
