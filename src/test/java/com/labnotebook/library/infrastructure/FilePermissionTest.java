package com.labnotebook.library.infrastructure;

import com.labnotebook.library.support.TestLibrary;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** NFR-08: journal files created by SQLite while writing inherit the owner-only mode of the database. */
class FilePermissionTest {
    @TempDir
    Path dir;

    @Test
    void walAndShmFilesAreOwnerOnlyWhileAWriteIsOpen() throws Exception {
        TestLibrary lib = TestLibrary.create(dir);
        lib.book("Permission probe");
        try (var c = lib.rawConnection(); var st = c.createStatement()) {
            st.execute("BEGIN IMMEDIATE");
            st.executeUpdate("UPDATE books SET title = 'Permission probe 2'");
            Path wal = Path.of(lib.dbFile + "-wal");
            Path shm = Path.of(lib.dbFile + "-shm");
            assertTrue(Files.exists(wal), "WAL mode is active");
            assertEquals("rw-------", PosixFilePermissions.toString(Files.getPosixFilePermissions(wal)));
            assertEquals("rw-------", PosixFilePermissions.toString(Files.getPosixFilePermissions(shm)));
            st.execute("ROLLBACK");
        }
        assertEquals("rw-------", PosixFilePermissions.toString(Files.getPosixFilePermissions(lib.dbFile)));
    }
}
