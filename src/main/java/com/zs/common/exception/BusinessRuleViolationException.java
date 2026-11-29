package com.zs.common.exception;

/**
 * Thrown when a request is well-formed but conflicts with the current state of the domain
 * (e.g. dispatching an order that is already delivered, or with insufficient released stock).
 * Translated to HTTP 409 Conflict.
 */
public class BusinessRuleViolationException extends RuntimeException {

    public BusinessRuleViolationException(String message) {
        super(message);
    }
}
