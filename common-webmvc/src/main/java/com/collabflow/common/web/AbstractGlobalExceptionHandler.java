package com.collabflow.common.web;

import java.time.Instant;
import java.util.Map;
import java.util.stream.Collectors;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.context.request.ServletWebRequest;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;

import com.collabflow.common.dto.ErrorResponse;
import com.collabflow.common.exception.BadRequestException;
import com.collabflow.common.exception.ConflictException;
import com.collabflow.common.exception.ForbiddenException;
import com.collabflow.common.exception.GoneException;
import com.collabflow.common.exception.ResourceNotFoundException;
import com.collabflow.common.exception.TooManyRequestsException;

import jakarta.validation.ConstraintViolationException;
import lombok.extern.slf4j.Slf4j;

@Slf4j
public abstract class AbstractGlobalExceptionHandler extends ResponseEntityExceptionHandler {

    @ExceptionHandler(ResourceNotFoundException.class)
    public ResponseEntity<Object> handleNotFound(ResourceNotFoundException ex, WebRequest request) {
        return response(HttpStatus.NOT_FOUND, ex.getMessage(), request, null, new HttpHeaders());
    }

    @ExceptionHandler(BadRequestException.class)
    public ResponseEntity<Object> handleBadRequest(BadRequestException ex, WebRequest request) {
        return response(HttpStatus.BAD_REQUEST, ex.getMessage(), request, null, new HttpHeaders());
    }

    @ExceptionHandler(ForbiddenException.class)
    public ResponseEntity<Object> handleForbidden(ForbiddenException ex, WebRequest request) {
        return response(HttpStatus.FORBIDDEN, ex.getMessage(), request, null, new HttpHeaders());
    }

    @ExceptionHandler(GoneException.class)
    public ResponseEntity<Object> handleGone(GoneException ex, WebRequest request) {
        return response(HttpStatus.GONE, ex.getMessage(), request, null, new HttpHeaders());
    }

    @ExceptionHandler(ConstraintViolationException.class)
    public ResponseEntity<Object> handleConstraintViolation(ConstraintViolationException ex, WebRequest request) {
        return response(HttpStatus.BAD_REQUEST, "Invalid request parameters", request, null, new HttpHeaders());
    }

    @ExceptionHandler(ConflictException.class)
    public ResponseEntity<Object> handleConflict(ConflictException ex, WebRequest request) {
        return response(HttpStatus.CONFLICT, ex.getMessage(), request, null, new HttpHeaders());
    }

    @ExceptionHandler(DataIntegrityViolationException.class)
    public ResponseEntity<Object> handleDataIntegrityViolation(DataIntegrityViolationException ex,
            WebRequest request) {
        log.warn("Data integrity violation during request: {}", ex.getMessage());
        return response(HttpStatus.CONFLICT, "The request conflicts with existing data", request, null,
                new HttpHeaders());
    }

    @ExceptionHandler(OptimisticLockingFailureException.class)
    public ResponseEntity<Object> handleOptimisticLock(OptimisticLockingFailureException ex, WebRequest request) {
        return response(HttpStatus.CONFLICT, "The resource was modified by another user", request, null,
                new HttpHeaders());
    }

    @ExceptionHandler(TooManyRequestsException.class)
    public ResponseEntity<Object> handleRateLimit(TooManyRequestsException ex, WebRequest request) {
        HttpHeaders headers = new HttpHeaders();
        headers.set(HttpHeaders.RETRY_AFTER, String.valueOf(ex.getRetryAfterSeconds()));
        return response(HttpStatus.TOO_MANY_REQUESTS, ex.getMessage(), request, null, headers);
    }

    @ExceptionHandler(ResponseStatusException.class)
    public ResponseEntity<Object> handleResponseStatus(ResponseStatusException ex, WebRequest request) {
        HttpStatusCode status = ex.getStatusCode();
        String message = ex.getReason() != null ? ex.getReason() : status.toString();
        return response(status, message, request, null, new HttpHeaders());
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<Object> handleUnexpected(Exception ex, WebRequest request) {
        log.error("Unhandled exception while processing request", ex);
        return response(HttpStatus.INTERNAL_SERVER_ERROR, "An unexpected error occurred", request, null,
                new HttpHeaders());
    }

    @Override
    protected ResponseEntity<Object> handleExceptionInternal(Exception ex, Object body, HttpHeaders headers,
            HttpStatusCode statusCode, WebRequest request) {
        Map<String, String> fieldErrors = null;
        String message = "Request could not be processed";

        if (ex instanceof MethodArgumentNotValidException validationEx) {
            fieldErrors = validationEx.getBindingResult().getFieldErrors().stream()
                    .collect(Collectors.toMap(FieldError::getField,
                            error -> String.valueOf(error.getDefaultMessage()), (first, second) -> first));
            message = "Validation failed";
        } else if (ex instanceof MethodArgumentTypeMismatchException mismatch) {
            message = "Invalid value for parameter '" + mismatch.getName() + "'";
        } else if (ex instanceof MissingServletRequestParameterException missing) {
            message = "Missing parameter '" + missing.getParameterName() + "'";
        } else if (ex instanceof HttpMessageNotReadableException) {
            message = "Malformed request body";
        }

        return super.handleExceptionInternal(ex, body(statusCode, message, request, fieldErrors), headers, statusCode,
                request);
    }

    private ResponseEntity<Object> response(HttpStatusCode status, String message, WebRequest request,
            Map<String, String> fieldErrors, HttpHeaders headers) {
        return new ResponseEntity<>(body(status, message, request, fieldErrors), headers, status);
    }

    private ErrorResponse body(HttpStatusCode status, String message, WebRequest request,
            Map<String, String> fieldErrors) {
        return ErrorResponse.builder()
                .timestamp(Instant.now().toString())
                .status(status.value())
                .error(status.toString())
                .message(message)
                .path(path(request))
                .fieldErrors(fieldErrors)
                .build();
    }

    private String path(WebRequest request) {
        if (request instanceof ServletWebRequest servletRequest) {
            return servletRequest.getRequest().getRequestURI();
        }
        String description = request.getDescription(false);
        return description.startsWith("uri=") ? description.substring(4) : description;
    }
}
