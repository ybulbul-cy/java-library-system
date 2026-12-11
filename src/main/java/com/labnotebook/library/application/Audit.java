package com.labnotebook.library.application;

import com.labnotebook.library.repository.AuditRepository;
import com.labnotebook.library.repository.Tx;

import java.time.Instant;

/**
 * Writes audit events inside the caller's transaction. Details carry only
 * identifiers and state changes, never names or contact data.
 */
final class Audit {
    private final AuditRepository repository;

    Audit(AuditRepository repository) {
        this.repository = repository;
    }

    void record(Tx tx, AuditAction action, String entityType, Long entityId, Instant at, String details) {
        repository.record(tx, action, entityType, entityId, at, details);
    }
}
