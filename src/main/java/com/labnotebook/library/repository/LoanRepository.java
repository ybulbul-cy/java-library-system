package com.labnotebook.library.repository;

import com.labnotebook.library.domain.Loan;

import java.time.Instant;
import java.time.LocalDate;
import java.util.Optional;

public interface LoanRepository {
    Loan insert(Tx tx, long copyId, long memberId, Instant borrowedAt, LocalDate dueDate);

    Optional<Loan> findById(Tx tx, long id);

    Optional<Loan> findActiveByCopy(Tx tx, long copyId);

    int countActiveByMember(Tx tx, long memberId);

    int countOverdueByMember(Tx tx, long memberId, LocalDate today);

    int countActiveByBook(Tx tx, long bookId);

    /** Closes an open loan; returns false if it was already closed. */
    boolean markReturned(Tx tx, long loanId, Instant returnedAt, LocalDate returnedOn);

    /** Applies one renewal to an open, not yet renewed loan; returns false otherwise. */
    boolean renew(Tx tx, long loanId, LocalDate newDueDate);
}
