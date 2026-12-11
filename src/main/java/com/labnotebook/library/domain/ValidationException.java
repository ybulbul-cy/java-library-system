package com.labnotebook.library.domain;

/** Validation failure; message is safe to display. */
public final class ValidationException extends LibraryException {
    private static final long serialVersionUID = 1L;

    public ValidationException(String message) {
        super(message);
    }
}
