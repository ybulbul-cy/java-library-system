package com.labnotebook.library.domain;

/** Conflict failure; message is safe to display. */
public final class ConflictException extends LibraryException {
    private static final long serialVersionUID = 1L;

    public ConflictException(String message) {
        super(message);
    }
}
