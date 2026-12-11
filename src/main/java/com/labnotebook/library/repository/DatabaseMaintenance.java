package com.labnotebook.library.repository;

import com.labnotebook.library.application.IntegrityReport;

import java.nio.file.Path;

/** Storage-level maintenance used by backup, verify and restore. */
public interface DatabaseMaintenance {
    /** The live database file. */
    Path databaseFile();

    /** Writes a transactionally consistent, self-contained snapshot of the live DB to {@code target}. */
    void snapshotTo(Path target);

    /** Verifies the live database. */
    IntegrityReport verifyLive();

    /** Opens {@code file} without creating or migrating it and verifies it. */
    IntegrityReport verifyFile(Path file);
}
