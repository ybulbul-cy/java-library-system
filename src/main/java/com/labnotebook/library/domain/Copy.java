package com.labnotebook.library.domain;

import java.time.Instant;

/** A physical copy identified by a unique inventory code. Immutable. */
public record Copy(long id, long bookId, String inventoryCode, CopyStatus status, Instant createdAt,
                   Instant withdrawnAt) {
}
