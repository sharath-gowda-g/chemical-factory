package com.zs.common.exception;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;

/**
 * Sign-in refused because the account is temporarily locked after too many failed attempts.
 * Translated to HTTP 423 Locked.
 */
public class AccountLockedException extends RuntimeException {

    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HH:mm");

    public AccountLockedException(LocalDateTime lockedUntil) {
        super("Too many failed sign-in attempts. Try again after " + lockedUntil.format(TIME) + ".");
    }
}
