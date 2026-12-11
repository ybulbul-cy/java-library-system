package com.labnotebook.library.infrastructure.sqlite;

import com.labnotebook.library.application.IntegrityReport;
import com.labnotebook.library.repository.DatabaseMaintenance;

import java.nio.file.Path;

/**
 * Maintenance without an open live database: used by the command-line actions
 * that only read or restore a backup file. Nothing is created or migrated.
 */
public final class OfflineMaintenance implements DatabaseMaintenance {
    private final Path protectedFile;

    /** @param protectedFile a live database path that must never be a restore target, or {@code null} */
    public OfflineMaintenance(Path protectedFile) {
        this.protectedFile = protectedFile == null ? null : protectedFile.toAbsolutePath().normalize();
    }

    @Override
    public Path databaseFile() {
        return protectedFile;
    }

    @Override
    public void snapshotTo(Path target) {
        throw new IllegalStateException("no live database is open");
    }

    @Override
    public IntegrityReport verifyLive() {
        throw new IllegalStateException("no live database is open");
    }

    @Override
    public IntegrityReport verifyFile(Path file) {
        return SqliteMaintenance.verify(SqliteDatabase.openExistingReadOnly(file));
    }
}
