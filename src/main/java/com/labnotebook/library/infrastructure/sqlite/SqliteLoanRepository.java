package com.labnotebook.library.infrastructure.sqlite;

import com.labnotebook.library.domain.Loan;
import com.labnotebook.library.repository.LoanRepository;
import com.labnotebook.library.repository.Tx;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Optional;

public final class SqliteLoanRepository implements LoanRepository {
    private static final String COLUMNS =
            "id, copy_id, member_id, borrowed_at, due_date, returned_at, returned_on, renewal_count";

    @Override
    public Loan insert(Tx tx, long copyId, long memberId, Instant borrowedAt, LocalDate dueDate) {
        long id = Jdbc.insertReturningId(tx,
                "INSERT INTO loans (copy_id, member_id, borrowed_at, due_date, renewal_count) "
                        + "VALUES (?, ?, ?, ?, 0) RETURNING id",
                copyId, memberId, Times.format(borrowedAt), Times.format(dueDate));
        return findById(tx, id).orElseThrow();
    }

    @Override
    public Optional<Loan> findById(Tx tx, long id) {
        return Jdbc.queryOne(tx, "SELECT " + COLUMNS + " FROM loans WHERE id = ?", SqliteLoanRepository::map, id);
    }

    @Override
    public Optional<Loan> findActiveByCopy(Tx tx, long copyId) {
        return Jdbc.queryOne(tx, "SELECT " + COLUMNS + " FROM loans WHERE copy_id = ? AND returned_at IS NULL",
                SqliteLoanRepository::map, copyId);
    }

    @Override
    public int countActiveByMember(Tx tx, long memberId) {
        return (int) Jdbc.queryLong(tx, "SELECT count(*) FROM loans WHERE member_id = ? AND returned_at IS NULL",
                memberId);
    }

    @Override
    public int countOverdueByMember(Tx tx, long memberId, LocalDate today) {
        return (int) Jdbc.queryLong(tx,
                "SELECT count(*) FROM loans WHERE member_id = ? AND returned_at IS NULL AND due_date < ?",
                memberId, Times.format(today));
    }

    @Override
    public int countActiveByBook(Tx tx, long bookId) {
        return (int) Jdbc.queryLong(tx, "SELECT count(*) FROM loans l JOIN copies c ON c.id = l.copy_id "
                + "WHERE c.book_id = ? AND l.returned_at IS NULL", bookId);
    }

    @Override
    public boolean markReturned(Tx tx, long loanId, Instant returnedAt, LocalDate returnedOn) {
        return Jdbc.update(tx, "UPDATE loans SET returned_at = ?, returned_on = ? WHERE id = ? AND returned_at IS NULL",
                Times.format(returnedAt), Times.format(returnedOn), loanId) == 1;
    }

    @Override
    public boolean renew(Tx tx, long loanId, LocalDate newDueDate) {
        return Jdbc.update(tx, "UPDATE loans SET due_date = ?, renewal_count = renewal_count + 1 "
                + "WHERE id = ? AND returned_at IS NULL AND renewal_count = 0", Times.format(newDueDate), loanId) == 1;
    }

    private static Loan map(ResultSet rs) throws SQLException {
        return new Loan(rs.getLong("id"), rs.getLong("copy_id"), rs.getLong("member_id"),
                Times.parseInstant(rs.getString("borrowed_at")), Times.parseDate(rs.getString("due_date")),
                Times.parseInstant(rs.getString("returned_at")), Times.parseDate(rs.getString("returned_on")),
                rs.getInt("renewal_count"));
    }
}
