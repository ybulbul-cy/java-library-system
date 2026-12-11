package com.labnotebook.library.domain;

import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.time.LocalDate;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class LoanPolicyTest {
    private static final Instant T = Instant.parse("2026-01-01T00:00:00Z");
    private static final LocalDate D = LocalDate.of(2026, 3, 10);

    private static Member member(MemberStatus s) {
        return new Member(1, "ABC-123", "n", null, s, T, T, s == MemberStatus.INACTIVE ? T : null);
    }

    private static Copy copy(CopyStatus s) {
        return new Copy(1, 1, "CODE-1", s, T, s == CopyStatus.WITHDRAWN ? T : null);
    }

    private static Book book(boolean archived) {
        return new Book(1, null, "t", "a", "c", null, T, T, archived ? T : null);
    }

    @Test
    void dueDateIsFourteenDaysLater() {
        assertEquals(LocalDate.of(2026, 3, 24), LoanPolicy.dueDateFor(D));
    }

    @Test
    void borrowRules() {
        assertDoesNotThrow(() -> LoanPolicy.assertCanBorrow(member(MemberStatus.ACTIVE), copy(CopyStatus.AVAILABLE),
                book(false), 2, 0));
        assertThrows(ConflictException.class, () -> LoanPolicy.assertCanBorrow(member(MemberStatus.INACTIVE),
                copy(CopyStatus.AVAILABLE), book(false), 0, 0));
        assertThrows(ConflictException.class, () -> LoanPolicy.assertCanBorrow(member(MemberStatus.ACTIVE),
                copy(CopyStatus.LOANED), book(false), 0, 0));
        assertThrows(ConflictException.class, () -> LoanPolicy.assertCanBorrow(member(MemberStatus.ACTIVE),
                copy(CopyStatus.WITHDRAWN), book(false), 0, 0));
        assertThrows(ConflictException.class, () -> LoanPolicy.assertCanBorrow(member(MemberStatus.ACTIVE),
                copy(CopyStatus.AVAILABLE), book(true), 0, 0));
        assertThrows(ConflictException.class, () -> LoanPolicy.assertCanBorrow(member(MemberStatus.ACTIVE),
                copy(CopyStatus.AVAILABLE), book(false), 3, 0));
        assertThrows(ConflictException.class, () -> LoanPolicy.assertCanBorrow(member(MemberStatus.ACTIVE),
                copy(CopyStatus.AVAILABLE), book(false), 0, 1));
    }

    @Test
    void renewRules() {
        Loan open = new Loan(1, 1, 1, T, D, null, null, 0);
        assertDoesNotThrow(() -> LoanPolicy.assertCanRenew(open, member(MemberStatus.ACTIVE), D, 0));
        assertEquals(D.plusDays(14), LoanPolicy.renewedDueDate(open));
        assertThrows(ConflictException.class, () -> LoanPolicy.assertCanRenew(open, member(MemberStatus.ACTIVE),
                D.plusDays(1), 0));
        assertThrows(ConflictException.class, () -> LoanPolicy.assertCanRenew(open, member(MemberStatus.INACTIVE),
                D, 0));
        assertThrows(ConflictException.class, () -> LoanPolicy.assertCanRenew(open, member(MemberStatus.ACTIVE),
                D, 1));
        Loan renewed = new Loan(1, 1, 1, T, D, null, null, 1);
        assertThrows(ConflictException.class, () -> LoanPolicy.assertCanRenew(renewed, member(MemberStatus.ACTIVE),
                D, 0));
        Loan closed = new Loan(1, 1, 1, T, D, T, D, 0);
        assertThrows(ConflictException.class, () -> LoanPolicy.assertCanRenew(closed, member(MemberStatus.ACTIVE),
                D, 0));
    }

    @Test
    void overdueAndLateness() {
        Loan open = new Loan(1, 1, 1, T, D, null, null, 0);
        assertFalse(open.isOverdue(D), "not overdue on the due date");
        assertTrue(open.isOverdue(D.plusDays(1)), "overdue the day after");
        assertFalse(new Loan(1, 1, 1, T, D, T, D, 0).wasReturnedLate());
        assertTrue(new Loan(1, 1, 1, T, D, T, D.plusDays(1), 0).wasReturnedLate());
        assertFalse(new Loan(1, 1, 1, T, D, T, D.plusDays(5), 0).isOverdue(D.plusDays(9)));
    }
}
