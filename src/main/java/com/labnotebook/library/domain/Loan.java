package com.labnotebook.library.domain;

import java.time.Instant;
import java.time.LocalDate;

/** A loan of one copy to one member. Immutable. */
public record Loan(long id, long copyId, long memberId, Instant borrowedAt, LocalDate dueDate,
                   Instant returnedAt, LocalDate returnedOn, int renewalCount) {

    public boolean isActive() {
        return returnedAt == null;
    }

    /** Overdue when still open and the due date is strictly before {@code today}. */
    public boolean isOverdue(LocalDate today) {
        return isActive() && dueDate.isBefore(today);
    }

    /** Historical lateness: returned on a local date after the due date. */
    public boolean wasReturnedLate() {
        return returnedOn != null && returnedOn.isAfter(dueDate);
    }
}
