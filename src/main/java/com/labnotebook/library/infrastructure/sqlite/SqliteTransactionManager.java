package com.labnotebook.library.infrastructure.sqlite;

import com.labnotebook.library.repository.TransactionManager;

import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;

/**
 * One connection per unit of work. Writes start with BEGIN IMMEDIATE so the
 * write lock is taken before any read: two concurrent borrows of the same copy
 * are serialised and the second one sees the first one's result.
 */
public final class SqliteTransactionManager implements TransactionManager {
    private final SqliteDatabase db;

    public SqliteTransactionManager(SqliteDatabase db) {
        this.db = db;
    }

    @Override
    public <T> T write(Work<T> work) {
        return run("BEGIN IMMEDIATE", work);
    }

    @Override
    public <T> T read(Work<T> work) {
        return run("BEGIN DEFERRED", work);
    }

    private <T> T run(String begin, Work<T> work) {
        try (Connection c = db.connect(); Statement st = c.createStatement()) {
            st.execute(begin);
            T result;
            try {
                result = work.run(new SqliteTx(c));
            } catch (RuntimeException | Error e) {
                rollback(st, e);
                throw e;
            }
            try {
                st.execute("COMMIT");
            } catch (SQLException e) {
                rollback(st, e);
                throw e;
            }
            return result;
        } catch (SQLException e) {
            throw SqlErrors.translate("transaction", e);
        }
    }

    private static void rollback(Statement st, Throwable cause) {
        try {
            st.execute("ROLLBACK");
        } catch (SQLException e) {
            cause.addSuppressed(e);
        }
    }
}
