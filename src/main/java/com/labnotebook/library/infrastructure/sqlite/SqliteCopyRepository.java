package com.labnotebook.library.infrastructure.sqlite;

import com.labnotebook.library.domain.Copy;
import com.labnotebook.library.domain.CopyStatus;
import com.labnotebook.library.repository.CopyRepository;
import com.labnotebook.library.repository.Tx;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

public final class SqliteCopyRepository implements CopyRepository {
    private static final String COLUMNS = "id, book_id, inventory_code, status, created_at, withdrawn_at";

    @Override
    public Copy insert(Tx tx, long bookId, String inventoryCode, Instant now) {
        long id = Jdbc.insertReturningId(tx,
                "INSERT INTO copies (book_id, inventory_code, status, created_at) VALUES (?, ?, 'AVAILABLE', ?) RETURNING id",
                bookId, inventoryCode, Times.format(now));
        return findById(tx, id).orElseThrow();
    }

    @Override
    public Optional<Copy> findById(Tx tx, long id) {
        return Jdbc.queryOne(tx, "SELECT " + COLUMNS + " FROM copies WHERE id = ?", SqliteCopyRepository::map, id);
    }

    @Override
    public Optional<Copy> findByCode(Tx tx, String inventoryCode) {
        return Jdbc.queryOne(tx, "SELECT " + COLUMNS + " FROM copies WHERE inventory_code = ?",
                SqliteCopyRepository::map, inventoryCode);
    }

    @Override
    public List<Copy> listByBook(Tx tx, long bookId) {
        return Jdbc.query(tx, "SELECT " + COLUMNS + " FROM copies WHERE book_id = ? ORDER BY inventory_code",
                SqliteCopyRepository::map, bookId);
    }

    @Override
    public int countByBookAndStatus(Tx tx, long bookId, CopyStatus status) {
        return (int) Jdbc.queryLong(tx, "SELECT count(*) FROM copies WHERE book_id = ? AND status = ?",
                bookId, status.name());
    }

    @Override
    public boolean changeStatus(Tx tx, long copyId, CopyStatus expected, CopyStatus next, Instant withdrawnAt) {
        return Jdbc.update(tx, "UPDATE copies SET status = ?, withdrawn_at = ? WHERE id = ? AND status = ?",
                next.name(), Times.format(withdrawnAt), copyId, expected.name()) == 1;
    }

    private static Copy map(ResultSet rs) throws SQLException {
        return new Copy(rs.getLong("id"), rs.getLong("book_id"), rs.getString("inventory_code"),
                CopyStatus.valueOf(rs.getString("status")), Times.parseInstant(rs.getString("created_at")),
                Times.parseInstant(rs.getString("withdrawn_at")));
    }
}
