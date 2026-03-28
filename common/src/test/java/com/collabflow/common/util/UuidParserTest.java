package com.collabflow.common.util;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.collabflow.common.exception.BadRequestException;

class UuidParserTest {

    @Test
    void parseReturnsUuidForValidValue() {
        UUID id = UUID.randomUUID();
        assertEquals(id, UuidParser.parse(id.toString(), "id"));
    }

    @Test
    void parseRejectsBlankValue() {
        BadRequestException ex = assertThrows(BadRequestException.class,
                () -> UuidParser.parse("  ", "projectId"));
        assertEquals("projectId is required", ex.getMessage());
    }

    @Test
    void parseRejectsMalformedValue() {
        BadRequestException ex = assertThrows(BadRequestException.class,
                () -> UuidParser.parse("not-a-uuid", "projectId"));
        assertEquals("projectId must be a valid UUID", ex.getMessage());
    }

    @Test
    void isValidReportsValidity() {
        assertTrue(UuidParser.isValid(UUID.randomUUID().toString()));
        assertFalse(UuidParser.isValid("nope"));
        assertFalse(UuidParser.isValid(null));
    }
}
