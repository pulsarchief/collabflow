package com.collabflow.task.advice;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.web.context.request.ServletWebRequest;

import com.collabflow.common.dto.ErrorResponse;
import com.collabflow.common.exception.ResourceNotFoundException;
import com.collabflow.common.exception.TooManyRequestsException;

class GlobalExceptionHandlerTest {

    private final GlobalExceptionHandler handler = new GlobalExceptionHandler();

    private ServletWebRequest webRequest() {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/tasks");
        return new ServletWebRequest(request);
    }

    @Test
    void notFoundMapsTo404ErrorBody() {
        ResponseEntity<Object> response = handler.handleNotFound(
                new ResourceNotFoundException("Task not found"), webRequest());

        assertEquals(HttpStatus.NOT_FOUND, response.getStatusCode());
        ErrorResponse body = (ErrorResponse) response.getBody();
        assertEquals(404, body.getStatus());
        assertEquals("Task not found", body.getMessage());
        assertEquals("/tasks", body.getPath());
    }

    @Test
    void optimisticLockMapsTo409() {
        ResponseEntity<Object> response = handler.handleOptimisticLock(
                new OptimisticLockingFailureException("stale"), webRequest());

        assertEquals(HttpStatus.CONFLICT, response.getStatusCode());
        assertEquals("The resource was modified by another user",
                ((ErrorResponse) response.getBody()).getMessage());
    }

    @Test
    void rateLimitSetsRetryAfterHeader() {
        ResponseEntity<Object> response = handler.handleRateLimit(
                new TooManyRequestsException("Too many attempts.", 42), webRequest());

        assertEquals(HttpStatus.TOO_MANY_REQUESTS, response.getStatusCode());
        assertEquals("42", response.getHeaders().getFirst("Retry-After"));
    }
}
