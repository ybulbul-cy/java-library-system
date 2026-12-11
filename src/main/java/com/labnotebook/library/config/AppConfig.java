package com.labnotebook.library.config;

import java.nio.file.Path;
import java.time.ZoneId;

/**
 * Runtime configuration. There is deliberately no default database path: the
 * operator chooses where the data lives, so no well-known location exists.
 */
public record AppConfig(Path databaseFile, ZoneId zone, Path exportsDir, AppClock clock) {
    public AppConfig {
        if (databaseFile == null) {
            throw new IllegalArgumentException("database file is required");
        }
        databaseFile = databaseFile.toAbsolutePath().normalize();
        exportsDir = (exportsDir == null ? Path.of("exports") : exportsDir).toAbsolutePath().normalize();
    }
}
