package com.labnotebook.library.domain;

import java.time.Instant;

/** A catalogue title. Immutable. */
public record Book(long id, String isbn, String title, String author, String category, Integer year,
                   Instant createdAt, Instant updatedAt, Instant archivedAt) {
    public boolean isArchived() {
        return archivedAt != null;
    }
}
