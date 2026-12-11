package com.labnotebook.library.repository;

import com.labnotebook.library.application.AuditAction;

import java.time.Instant;
import java.util.List;

public interface AuditRepository {
    void record(Tx tx, AuditAction action, String entityType, Long entityId, Instant at, String details);

    List<AuditEntry> listForEntity(Tx tx, String entityType, long entityId);

    long count(Tx tx);

    record AuditEntry(long id, String action, String entityType, Long entityId, Instant occurredAt,
                      String details) {
    }
}
