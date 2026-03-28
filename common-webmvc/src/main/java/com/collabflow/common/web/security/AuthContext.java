package com.collabflow.common.web.security;

import java.util.UUID;

import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;

import com.collabflow.common.enums.PlatformRole;
import com.collabflow.common.security.AuthenticatedUser;

public final class AuthContext {

    private AuthContext() {
    }

    public static AuthenticatedUser currentUser() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication == null) {
            throw new IllegalStateException("No authenticated user in the security context");
        }
        Object principal = authentication.getPrincipal();
        if (principal instanceof AuthenticatedUser authenticatedUser) {
            return authenticatedUser;
        }
        if (principal instanceof String subject) {
            return new AuthenticatedUser(UUID.fromString(subject), null, PlatformRole.USER);
        }
        throw new IllegalStateException("No authenticated user in the security context");
    }

    public static UUID currentUserId() {
        return currentUser().userId();
    }

    public static String currentEmail() {
        return currentUser().email();
    }

    public static PlatformRole currentPlatformRole() {
        PlatformRole role = currentUser().platformRole();
        return role == null ? PlatformRole.USER : role;
    }

    public static String currentToken() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication == null || authentication.getCredentials() == null) {
            return null;
        }
        return String.valueOf(authentication.getCredentials());
    }
}
