package com.labnotebook.library.infrastructure.sqlite;

import com.labnotebook.library.domain.ConflictException;
import com.labnotebook.library.domain.LibraryException;
import com.labnotebook.library.domain.StorageException;
import org.sqlite.SQLiteErrorCode;
import org.sqlite.SQLiteException;

import java.sql.SQLException;

/** Maps JDBC failures to operator-safe exceptions. SQL text and values never reach the message. */
final class SqlErrors {
    private SqlErrors() {
    }

    static LibraryException translate(String operation, SQLException e) {
        if (e instanceof SQLiteException se) {
            SQLiteErrorCode code = se.getResultCode();
            if (code == SQLiteErrorCode.SQLITE_BUSY || code == SQLiteErrorCode.SQLITE_LOCKED
                    || code == SQLiteErrorCode.SQLITE_BUSY_SNAPSHOT || code == SQLiteErrorCode.SQLITE_BUSY_RECOVERY) {
                return new StorageException("the database is busy (in use by another process); try again", e);
            }
            if (code == SQLiteErrorCode.SQLITE_CONSTRAINT_UNIQUE || code == SQLiteErrorCode.SQLITE_CONSTRAINT_PRIMARYKEY) {
                return new ConflictException("a record with the same unique value already exists");
            }
            if (code == SQLiteErrorCode.SQLITE_CONSTRAINT_TRIGGER) {
                return new ConflictException("operation not allowed: history and identifiers are protected");
            }
            if (code != null && code.name().startsWith("SQLITE_CONSTRAINT")) {
                return new ConflictException("operation violates a data integrity rule");
            }
            if (code == SQLiteErrorCode.SQLITE_READONLY || code == SQLiteErrorCode.SQLITE_CANTOPEN
                    || code == SQLiteErrorCode.SQLITE_PERM) {
                return new StorageException("cannot write the database file (permissions or path)", e);
            }
            if (code == SQLiteErrorCode.SQLITE_CORRUPT || code == SQLiteErrorCode.SQLITE_NOTADB) {
                return new StorageException("the database file is damaged or is not a database", e);
            }
            if (code == SQLiteErrorCode.SQLITE_FULL) {
                return new StorageException("disk is full", e);
            }
        }
        return new StorageException("storage error during " + operation, e);
    }
}
