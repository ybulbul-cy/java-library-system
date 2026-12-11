package com.labnotebook.library.application;

import java.time.Instant;
import java.time.LocalDate;

/** Report row describing one loan. Contains no member contact data. */
public record LoanSummary(long loanId, String inventoryCode, long bookId, String title, String memberNo,
                          String memberName, Instant borrowedAt, LocalDate dueDate, Instant returnedAt,
                          LocalDate returnedOn, int renewalCount) {

    public boolean isActive() {
        return returnedAt == null;
    }

    public boolean isOverdue(LocalDate today) {
        return returnedAt == null && dueDate.isBefore(today);
    }

    public boolean wasReturnedLate() {
        return returnedOn != null && returnedOn.isAfter(dueDate);
    }

    /** Days past due as of {@code today} for an open loan, or at return for a closed one; never negative. */
    public long daysLate(LocalDate today) {
        LocalDate end = returnedOn != null ? returnedOn : today;
        long days = java.time.temporal.ChronoUnit.DAYS.between(dueDate, end);
        return Math.max(0, days);
    }
}
