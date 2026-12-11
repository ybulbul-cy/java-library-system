package com.labnotebook.library.domain;

import java.time.LocalDate;

/** Business rules for borrowing and renewing (SRS section 2). No I/O. */
public final class LoanPolicy {
    public static final int LOAN_DAYS = 14;
    public static final int MAX_ACTIVE_LOANS = 3;
    public static final int MAX_RENEWALS = 1;

    private LoanPolicy() {
    }

    public static LocalDate dueDateFor(LocalDate borrowDay) {
        return borrowDay.plusDays(LOAN_DAYS);
    }

    public static void assertCanBorrow(Member member, Copy copy, Book book, int activeLoans, int overdueLoans) {
        if (!member.isActive()) {
            throw new ConflictException("member is inactive and cannot borrow");
        }
        if (book.isArchived()) {
            throw new ConflictException("title is archived; its copies cannot be borrowed");
        }
        if (copy.status() != CopyStatus.AVAILABLE) {
            throw new ConflictException("copy is not available (status " + copy.status() + ")");
        }
        if (overdueLoans > 0) {
            throw new ConflictException("member has overdue loans");
        }
        if (activeLoans >= MAX_ACTIVE_LOANS) {
            throw new ConflictException("member already has " + MAX_ACTIVE_LOANS + " active loans");
        }
    }

    public static void assertCanRenew(Loan loan, Member member, LocalDate today, int memberOverdueLoans) {
        if (!loan.isActive()) {
            throw new ConflictException("loan is already returned");
        }
        if (!member.isActive()) {
            throw new ConflictException("member is inactive and cannot renew");
        }
        if (loan.renewalCount() >= MAX_RENEWALS) {
            throw new ConflictException("loan was already renewed");
        }
        if (today.isAfter(loan.dueDate())) {
            throw new ConflictException("loan is overdue and cannot be renewed");
        }
        if (memberOverdueLoans > 0) {
            throw new ConflictException("member has overdue loans");
        }
    }

    public static LocalDate renewedDueDate(Loan loan) {
        return loan.dueDate().plusDays(LOAN_DAYS);
    }
}
