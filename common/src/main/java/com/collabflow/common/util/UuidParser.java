package com.collabflow.common.util;

import java.util.UUID;

import com.collabflow.common.exception.BadRequestException;

/** Parses client-supplied UUIDs into a clean 400 instead of an uncaught 500. */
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
}
