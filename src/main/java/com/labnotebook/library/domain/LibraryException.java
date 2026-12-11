package com.labnotebook.library.domain;

/**
 * Base type for all expected, user-facing failures. Messages must be safe to
 * show to the operator: no stack traces, no SQL, no personal data.
 */
public abstract class LibraryException extends RuntimeException {
    private static final long serialVersionUID = 1L;

    protected LibraryException(String message) {
        super(message);
    }

    protected LibraryException(String message, Throwable cause) {
        super(message, cause);
    }
}
