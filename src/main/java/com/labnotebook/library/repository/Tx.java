package com.labnotebook.library.repository;

/**
 * Opaque unit-of-work handle. Services pass it to repository methods so that
 * every read and write of one operation runs inside the same transaction.
 */
public interface Tx {
}
