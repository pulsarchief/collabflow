package com.collabflow.common.dto;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Set;

import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validation;
import jakarta.validation.Validator;

import org.junit.jupiter.api.Test;

class TaskUpdateRequestTest {

    private final Validator validator = Validation.buildDefaultValidatorFactory().getValidator();

    @Test
    void blankTitleIsRejected() {
        TaskUpdateRequest req = new TaskUpdateRequest();
        req.setTitle("   ");

        Set<ConstraintViolation<TaskUpdateRequest>> violations = validator.validate(req);

        assertEquals(1, violations.size());
        assertEquals("title must not be blank", violations.iterator().next().getMessage());
    }

    @Test
    void missingTitleIsAllowedForPartialUpdates() {
        TaskUpdateRequest req = new TaskUpdateRequest();
        req.setStatus(com.collabflow.common.enums.TaskStatus.IN_PROGRESS);

        assertTrue(validator.validate(req).isEmpty());
    }
}
