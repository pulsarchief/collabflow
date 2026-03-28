package com.collabflow.common.util;

import java.util.UUID;

import com.collabflow.common.exception.BadRequestException;

public final class UuidParser {

    private UuidParser() {
    }

    public static UUID parse(String value, String fieldName) {
        if (value == null || value.isBlank()) {
            throw new BadRequestException(fieldName + " is required");
        }
        try {
            return UUID.fromString(value);
        } catch (IllegalArgumentException e) {
            throw new BadRequestException(fieldName + " must be a valid UUID");
        }
    }

    public static boolean isValid(String value) {
        if (value == null || value.isBlank()) {
            return false;
        }
        try {
            UUID.fromString(value);
            return true;
        } catch (IllegalArgumentException e) {
            return false;
        }
    }
}
