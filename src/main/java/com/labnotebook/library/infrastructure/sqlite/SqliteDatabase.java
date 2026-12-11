package com.labnotebook.library.infrastructure.sqlite;

import com.labnotebook.library.domain.StorageException;
import org.sqlite.SQLiteConfig;

import java.io.IOException;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermission;
import java.nio.file.attribute.PosixFilePermissions;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.Set;

/**
 * Connection factory for one SQLite database file. Every connection gets
 * foreign_keys=ON, busy_timeout=5s, synchronous=FULL, secure_delete=ON and
 * trusted_schema=OFF. A new database file is created owner-only (0600) in an
 * owner-only directory (0700) when the directory does not exist yet.
 */
public final class SqliteDatabase {
    /** Marks files created by this application ("LNLB"). */
    static final int APPLICATION_ID = 0x4C4E4C42;
    static final int BUSY_TIMEOUT_MS = 5000;

    private static final Set<PosixFilePermission> FILE_PERMS = PosixFilePermissions.fromString("rw-------");
    private static final Set<PosixFilePermission> DIR_PERMS = PosixFilePermissions.fromString("rwx------");

    private final Path file;
    private final boolean readOnly;

    private SqliteDatabase(Path file, boolean readOnly) {
        this.file = file;
        this.readOnly = readOnly;
    }

    /** Opens (creating securely if needed) and migrates the live database. */
    public static SqliteDatabase openAndMigrate(Path file) {
        Path abs = checkPath(file);
        createSecurelyIfMissing(abs);
        SqliteDatabase db = new SqliteDatabase(abs, false);
        new Migrator(db).migrate();
        return db;
    }

    /** Opens an existing file read-only without migrating (for backup verification). */
    static SqliteDatabase openExistingReadOnly(Path file) {
        Path abs = checkPath(file);
        if (!Files.isRegularFile(abs, LinkOption.NOFOLLOW_LINKS)) {
            throw new StorageException("file not found: " + abs.getFileName());
        }
        return new SqliteDatabase(abs, true);
    }

    /** Opens an existing file for maintenance (no creation, no migration). */
    static SqliteDatabase openExistingWritable(Path file) {
        Path abs = checkPath(file);
        if (!Files.isRegularFile(abs, LinkOption.NOFOLLOW_LINKS)) {
            throw new StorageException("file not found: " + abs.getFileName());
        }
        return new SqliteDatabase(abs, false);
    }

    public Path file() {
        return file;
    }

    Connection connect() throws SQLException {
        SQLiteConfig config = new SQLiteConfig();
        config.enforceForeignKeys(true);
        config.setBusyTimeout(BUSY_TIMEOUT_MS);
        config.setSynchronous(SQLiteConfig.SynchronousMode.FULL);
        config.setReadOnly(readOnly);
        Connection c = config.createConnection("jdbc:sqlite:" + file);
        try (Statement st = c.createStatement()) {
            st.execute("PRAGMA trusted_schema = OFF");
            if (!readOnly) {
                st.execute("PRAGMA secure_delete = ON");
            }
            try (ResultSet rs = st.executeQuery("PRAGMA foreign_keys")) {
                if (!rs.next() || rs.getInt(1) != 1) {
                    throw new SQLException("foreign key enforcement could not be enabled");
                }
            }
        } catch (SQLException e) {
            c.close();
            throw e;
        }
        return c;
    }

    private static Path checkPath(Path file) {
        if (file == null) {
            throw new StorageException("a database path is required");
        }
        Path abs = file.toAbsolutePath().normalize();
        String text = abs.toString();
        // sqlite-jdbc treats '?' as the start of URL options; refuse such paths.
        if (text.contains("?") || text.contains("#")) {
            throw new StorageException("database path must not contain '?' or '#'");
        }
        if (Files.isDirectory(abs)) {
            throw new StorageException("database path is a directory");
        }
        return abs;
    }

    private static void createSecurelyIfMissing(Path abs) {
        if (Files.exists(abs, LinkOption.NOFOLLOW_LINKS)) {
            if (Files.isSymbolicLink(abs)) {
                throw new StorageException("database path must not be a symbolic link");
            }
            return;
        }
        boolean posix = abs.getFileSystem().supportedFileAttributeViews().contains("posix");
        try {
            Path parent = abs.getParent();
            if (parent != null && !Files.exists(parent)) {
                if (posix) {
                    Files.createDirectories(parent, PosixFilePermissions.asFileAttribute(DIR_PERMS));
                } else {
                    Files.createDirectories(parent);
                }
            }
            if (posix) {
                Files.createFile(abs, PosixFilePermissions.asFileAttribute(FILE_PERMS));
            } else {
                Files.createFile(abs);
            }
        } catch (FileAlreadyExistsException e) {
            // created concurrently; fine
        } catch (IOException e) {
            throw new StorageException("cannot create the database file", e);
        }
    }

    /** True when the file is readable or writable by group/others (POSIX only). */
    public boolean permissionsTooOpen() {
        try {
            if (!file.getFileSystem().supportedFileAttributeViews().contains("posix")) {
                return false;
            }
            Set<PosixFilePermission> perms = Files.getPosixFilePermissions(file);
            return perms.contains(PosixFilePermission.GROUP_READ) || perms.contains(PosixFilePermission.GROUP_WRITE)
                    || perms.contains(PosixFilePermission.OTHERS_READ) || perms.contains(PosixFilePermission.OTHERS_WRITE);
        } catch (IOException e) {
            return false;
        }
    }

    static Set<PosixFilePermission> ownerOnlyFilePermissions() {
        return FILE_PERMS;
    }
}
