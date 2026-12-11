package com.labnotebook.library.infrastructure.sqlite;

import com.labnotebook.library.application.AuditAction;
import com.labnotebook.library.repository.AuditRepository;
import com.labnotebook.library.repository.Tx;

import java.time.Instant;
import java.util.List;

public final class SqliteAuditRepository implements AuditRepository {
    @Override
    public void record(Tx tx, AuditAction action, String entityType, Long entityId, Instant at, String details) {
        Jdbc.update(tx, "INSERT INTO audit_events (action, entity_type, entity_id, occurred_at, details) "
                + "VALUES (?, ?, ?, ?, ?)", action.name(), entityType, entityId, Times.format(at), details);
    }

    @Override
    public List<AuditEntry> listForEntity(Tx tx, String entityType, long entityId) {
        return Jdbc.query(tx, "SELECT id, action, entity_type, entity_id, occurred_at, details FROM audit_events "
                        + "WHERE entity_type = ? AND entity_id = ? ORDER BY id",
                rs -> {
                    long eid = rs.getLong("entity_id");
                    Long boxed = rs.wasNull() ? null : eid;
                    return new AuditEntry(rs.getLong("id"), rs.getString("action"), rs.getString("entity_type"),
                            boxed, Times.parseInstant(rs.getString("occurred_at")), rs.getString("details"));
                }, entityType, entityId);
    }

    @Override
    public long count(Tx tx) {
        return Jdbc.queryLong(tx, "SELECT count(*) FROM audit_events");
    }
}
