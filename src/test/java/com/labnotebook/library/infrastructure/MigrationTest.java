package com.labnotebook.library.infrastructure;

import com.labnotebook.library.domain.StorageException;
import com.labnotebook.library.infrastructure.sqlite.SqliteDatabase;
import com.labnotebook.library.support.TestLibrary;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.Statement;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** TC-01, FR-01, NFR-07 (versioned migrations), NFR-08 (file permissions). */
class MigrationTest {
    @TempDir
    Path dir;

    private static int scalarInt(Connection c, String sql) throws Exception {
        try (Statement st = c.createStatement(); ResultSet rs = st.executeQuery(sql)) {
            rs.next();
            return rs.getInt(1);
        }
    }

    private static String scalar(Connection c, String sql) throws Exception {
        try (Statement st = c.createStatement(); ResultSet rs = st.executeQuery(sql)) {
            rs.next();
            return rs.getString(1);
        }
    }

    @Test
    void freshDatabaseThenReopenKeepsSchemaVersionAndData() throws Exception {
        TestLibrary lib = TestLibrary.create(dir);
        lib.copy(lib.book("Persistent Title"));
        try (Connection c = lib.rawConnection()) {
            assertEquals(1, scalarInt(c, "SELECT count(*) FROM schema_version"));
            assertEquals(1, scalarInt(c, "SELECT max(version) FROM schema_version"));
            assertEquals("wal", scalar(c, "PRAGMA journal_mode"));
            assertEquals(1, scalarInt(c, "PRAGMA user_version"));
        }
        // reopen twice: no duplicate migration rows, no data loss
        SqliteDatabase.openAndMigrate(lib.dbFile);
        SqliteDatabase.openAndMigrate(lib.dbFile);
        try (Connection c = lib.rawConnection()) {
            assertEquals(1, scalarInt(c, "SELECT count(*) FROM schema_version"));
            assertEquals(1, scalarInt(c, "SELECT count(*) FROM books"));
            assertEquals(1, scalarInt(c, "SELECT count(*) FROM copies"));
            assertEquals(64, scalar(c, "SELECT checksum FROM schema_version").length());
        }
    }

    @Test
    void newDatabaseFileAndDirectoryAreOwnerOnly() throws Exception {
        Path db = dir.resolve("nested-" + System.nanoTime()).resolve("store.sqlite");
        SqliteDatabase sdb = SqliteDatabase.openAndMigrate(db);
        assertEquals("rw-------", PosixFilePermissions.toString(Files.getPosixFilePermissions(db)));
        assertEquals("rwx------", PosixFilePermissions.toString(Files.getPosixFilePermissions(db.getParent())));
        assertFalse(sdb.permissionsTooOpen());
        Path wal = db.resolveSibling(db.getFileName() + "-wal");
        if (Files.exists(wal)) {
            String perms = PosixFilePermissions.toString(Files.getPosixFilePermissions(wal));
            assertTrue(perms.endsWith("------"), "WAL file must not be group/other readable: " + perms);
        }
        Files.setPosixFilePermissions(db, PosixFilePermissions.fromString("rw-r--r--"));
        assertTrue(sdb.permissionsTooOpen());
    }

    @Test
    void foreignDatabaseIsNotModified() throws Exception {
        Path foreign = dir.resolve("other-app.db");
        try (Connection c = DriverManager.getConnection("jdbc:sqlite:" + foreign); Statement st = c.createStatement()) {
            st.execute("CREATE TABLE notes (id INTEGER PRIMARY KEY, body TEXT)");
        }
        StorageException e = assertThrows(StorageException.class, () -> SqliteDatabase.openAndMigrate(foreign));
        assertTrue(e.getMessage().contains("not a LAB NOTEBOOK"));
        try (Connection c = DriverManager.getConnection("jdbc:sqlite:" + foreign)) {
            assertEquals(0, scalarInt(c, "SELECT count(*) FROM sqlite_schema WHERE name = 'books'"));
        }
    }

    @Test
    void tamperedMigrationChecksumStopsStartup() throws Exception {
        TestLibrary lib = TestLibrary.create(dir);
        try (Connection c = lib.rawConnection(); Statement st = c.createStatement()) {
            st.execute("UPDATE schema_version SET checksum = 'deadbeef' WHERE version = 1");
        }
        StorageException e = assertThrows(StorageException.class, () -> SqliteDatabase.openAndMigrate(lib.dbFile));
        assertTrue(e.getMessage().contains("checksum"));
    }

    @Test
    void newerSchemaVersionIsRefused() throws Exception {
        TestLibrary lib = TestLibrary.create(dir);
        try (Connection c = lib.rawConnection(); Statement st = c.createStatement()) {
            st.execute("INSERT INTO schema_version VALUES (2, 'future', '2030-01-01T00:00:00.000000Z', 'x')");
        }
        StorageException e = assertThrows(StorageException.class, () -> SqliteDatabase.openAndMigrate(lib.dbFile));
        assertTrue(e.getMessage().contains("newer"));
    }

    @Test
    void rejectsUnsafePaths() {
        assertThrows(StorageException.class, () -> SqliteDatabase.openAndMigrate(dir.resolve("a?mode=memory")));
        assertThrows(StorageException.class, () -> SqliteDatabase.openAndMigrate(dir));
        assertThrows(StorageException.class, () -> SqliteDatabase.openAndMigrate(null));
    }

    @Test
    void symlinkedDatabaseIsRefused() throws Exception {
        Path real = dir.resolve("real.sqlite");
        SqliteDatabase.openAndMigrate(real);
        Path link = dir.resolve("link.sqlite");
        Files.createSymbolicLink(link, real);
        assertThrows(StorageException.class, () -> SqliteDatabase.openAndMigrate(link));
    }
}
