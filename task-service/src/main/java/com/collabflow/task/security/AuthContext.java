package com.collabflow.task.security;

import java.util.UUID;

import org.springframework.security.core.context.SecurityContextHolder;

public class AuthContext {

    public static UUID currentUserId() {
        return UUID.fromString(
                SecurityContextHolder
                        .getContext()
                        .getAuthentication()
                        .getName());
    }
}
