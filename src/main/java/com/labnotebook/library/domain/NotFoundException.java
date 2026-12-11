package com.labnotebook.library.domain;

/** NotFound failure; message is safe to display. */
public final class NotFoundException extends LibraryException {
    private static final long serialVersionUID = 1L;

    public NotFoundException(String message) {
        super(message);
    }
}
