package com.labnotebook.library.repository;

import com.labnotebook.library.domain.Copy;
import com.labnotebook.library.domain.CopyStatus;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

public interface CopyRepository {
    Copy insert(Tx tx, long bookId, String inventoryCode, Instant now);

    Optional<Copy> findById(Tx tx, long id);

    Optional<Copy> findByCode(Tx tx, String inventoryCode);

    List<Copy> listByBook(Tx tx, long bookId);

    int countByBookAndStatus(Tx tx, long bookId, CopyStatus status);

    /**
     * Compare-and-set status change. Returns false when the copy is no longer
     * in {@code expected} state, so callers never act on a stale read.
     */
    boolean changeStatus(Tx tx, long copyId, CopyStatus expected, CopyStatus next, Instant withdrawnAt);
}
