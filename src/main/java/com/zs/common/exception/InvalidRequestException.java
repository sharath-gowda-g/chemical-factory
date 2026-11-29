package com.zs.common.exception;

/**
 * Thrown when client input is semantically invalid (e.g. a wrong or expired verification code).
 * Translated to HTTP 400 Bad Request.
 */
public class InvalidRequestException extends RuntimeException {

    public InvalidRequestException(String message) {
        super(message);
    }
}
