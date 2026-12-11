package com.labnotebook.library.infrastructure.sqlite;

import com.labnotebook.library.repository.Tx;

import java.sql.Connection;

/** Unit of work bound to one JDBC connection. */
final class SqliteTx implements Tx {
    private final Connection connection;

    SqliteTx(Connection connection) {
        this.connection = connection;
    }

    static Connection connection(Tx tx) {
        if (!(tx instanceof SqliteTx sqliteTx)) {
            throw new IllegalArgumentException("not a SQLite unit of work");
        }
        return sqliteTx.connection;
    }
}
