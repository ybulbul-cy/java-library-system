package com.labnotebook.library.repository;

/** Runs work inside a database transaction; commits on success, rolls back on any exception. */
public interface TransactionManager {

    /** Write transaction. Acquires the write lock up front (SQLite BEGIN IMMEDIATE). */
    <T> T write(Work<T> work);

    /** Read-only consistent snapshot. */
    <T> T read(Work<T> work);

    @FunctionalInterface
    interface Work<T> {
        T run(Tx tx);
    }
}
