package com.labnotebook.library.domain;

/** Storage or file-system failure. The cause keeps technical details for logs only. */
public final class StorageException extends LibraryException {
    private static final long serialVersionUID = 1L;

    public StorageException(String message) {
        super(message);
    }

    public StorageException(String message, Throwable cause) {
        super(message, cause);
    }
}
