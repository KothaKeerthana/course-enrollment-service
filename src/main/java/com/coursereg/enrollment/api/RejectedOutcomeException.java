package com.coursereg.enrollment.api;

import org.springframework.http.HttpStatus;

/** Raised by the controller for service outcomes that map to an error response. */
final class RejectedOutcomeException extends RuntimeException {

    private final HttpStatus status;
    private final String code;

    RejectedOutcomeException(HttpStatus status, String code, String message) {
        super(message);
        this.status = status;
        this.code = code;
    }

    HttpStatus status() {
        return status;
    }

    String code() {
        return code;
    }
}
