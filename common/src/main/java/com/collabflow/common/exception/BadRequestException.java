package com.collabflow.common.exception;

/** Thrown for invalid client input. Mapped to HTTP 400. */
public class BadRequestException extends RuntimeException {

    public BadRequestException(String message) {
        super(message);
    }
}
