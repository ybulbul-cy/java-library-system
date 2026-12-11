package com.labnotebook.library.application;

import com.labnotebook.library.domain.ConflictException;
import com.labnotebook.library.domain.Copy;
import com.labnotebook.library.domain.CopyStatus;
import com.labnotebook.library.domain.Loan;
import com.labnotebook.library.domain.Member;
import com.labnotebook.library.domain.NotFoundException;
import com.labnotebook.library.repository.AuditRepository.AuditEntry;
import com.labnotebook.library.support.TestLibrary;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** FR-08, FR-09, FR-10, FR-11; TC-04, TC-05, TC-06, TC-08, TC-09, TC-10. */
class LoanServiceTest {
    @TempDir
    Path dir;
    TestLibrary lib;
    LoanService loans;

    @BeforeEach
    void setUp() {
        lib = TestLibrary.create(dir);
        loans = lib.app.loanService;
    }

    private Map<String, Long> counts() {
        return lib.app.tm.read(tx -> new com.labnotebook.library.infrastructure.sqlite.SqliteReportRepository()
                .tableCounts(tx));
    }

    @Test
    void tc04BorrowSetsDueDateStatusAndOneLoan() {
        Member m = lib.member("Borrower A");
        Copy c = lib.copy(lib.book("Fourteen Days"));
        Loan loan = loans.borrow(m.memberNo().toLowerCase(), " " + c.inventoryCode().toLowerCase() + " ");
        assertEquals(lib.today().plusDays(14), loan.dueDate());
        assertEquals(0, loan.renewalCount());
        assertTrue(loan.isActive());
        assertEquals(CopyStatus.LOANED, lib.app.catalog.findCopy(c.inventoryCode()).status());
        assertEquals(1L, counts().get("loans"));
        assertEquals(List.of("LOAN_BORROWED"), actions(loan.id()));
    }

    @Test
    void dueDateUsesConfiguredLocalDateNotUtc() {
        // 23:30 local on 2026-03-10 is 21:30 UTC the same day; 00:30 local on 03-11 is still 03-10 in UTC.
        lib.clock.set(java.time.Instant.parse("2026-03-10T22:30:00Z")); // 00:30 local, 2026-03-11
        Member m = lib.member("Night Owl");
        Copy c = lib.copy(lib.book("After Midnight"));
        Loan loan = loans.borrow(m.memberNo(), c.inventoryCode());
        assertEquals(java.time.LocalDate.of(2026, 3, 25), loan.dueDate());
    }

    @Test
    void tc05LoanedCopyOrInactiveMemberRejectedWithoutChange() {
        Member a = lib.member("First");
        Member b = lib.member("Second");
        Copy c = lib.copy(lib.book("Contested"));
        loans.borrow(a.memberNo(), c.inventoryCode());
        Map<String, Long> before = counts();
        assertThrows(ConflictException.class, () -> loans.borrow(b.memberNo(), c.inventoryCode()));
        Copy c2 = lib.copy(lib.book("Free one"));
        lib.app.memberService.deactivateMember(b.memberNo());
        Map<String, Long> afterDeactivate = counts();
        assertThrows(ConflictException.class, () -> loans.borrow(b.memberNo(), c2.inventoryCode()));
        assertEquals(CopyStatus.AVAILABLE, lib.app.catalog.findCopy(c2.inventoryCode()).status());
        assertEquals(before.get("loans"), counts().get("loans"));
        assertEquals(afterDeactivate, counts(), "rejected borrow writes nothing, not even audit");
        assertThrows(NotFoundException.class, () -> loans.borrow("NO-SUCH-MEMBER", c2.inventoryCode()));
        assertThrows(NotFoundException.class, () -> loans.borrow(a.memberNo(), "NO-SUCH-COPY"));
    }

    @Test
    void tc06FourthLoanAndOverdueLoanAreRejected() {
        Member m = lib.member("Heavy Reader");
        Copy[] cs = new Copy[5];
        for (int i = 0; i < cs.length; i++) {
            cs[i] = lib.copy(lib.book("Stack " + i));
        }
        for (int i = 0; i < 3; i++) {
            loans.borrow(m.memberNo(), cs[i].inventoryCode());
        }
        ConflictException fourth = assertThrows(ConflictException.class, () -> loans.borrow(m.memberNo(), cs[3].inventoryCode()));
        assertTrue(fourth.getMessage().contains("3 active loans"));
        loans.returnLoan(cs[0].inventoryCode());
        loans.borrow(m.memberNo(), cs[3].inventoryCode()); // back under the limit

        Member late = lib.member("Late Reader");
        Copy lc = lib.copy(lib.book("Overdue Title"));
        loans.borrow(late.memberNo(), lc.inventoryCode());
        lib.advanceDays(15);
        ConflictException overdue = assertThrows(ConflictException.class,
                () -> loans.borrow(late.memberNo(), cs[4].inventoryCode()));
        assertTrue(overdue.getMessage().contains("overdue"));
        loans.returnLoan(lc.inventoryCode());
        loans.borrow(late.memberNo(), cs[4].inventoryCode()); // allowed again once the late copy is back
    }

    @Test
    void tc08ReturnClosesLoanAndDuplicateReturnIsRejected() {
        Member m = lib.member("Returner");
        Copy c = lib.copy(lib.book("Back Again"));
        Loan borrowed = loans.borrow(m.memberNo(), c.inventoryCode());
        lib.advanceDays(3);
        Loan closed = loans.returnLoan(c.inventoryCode());
        assertEquals(borrowed.id(), closed.id());
        assertNotNull(closed.returnedAt());
        assertEquals(lib.today(), closed.returnedOn());
        assertFalse(closed.wasReturnedLate());
        assertEquals(CopyStatus.AVAILABLE, lib.app.catalog.findCopy(c.inventoryCode()).status());
        Map<String, Long> before = counts();
        assertThrows(ConflictException.class, () -> loans.returnLoan(c.inventoryCode()));
        assertEquals(before, counts(), "duplicate return changes nothing");
        assertEquals(closed, loans.findLoan(borrowed.id()));
        assertEquals(List.of("LOAN_BORROWED", "LOAN_RETURNED"), actions(borrowed.id()));
        // the copy can be lent again; the old loan stays in history
        loans.borrow(m.memberNo(), c.inventoryCode());
        assertEquals(2, lib.app.reports.copyHistory(c.inventoryCode()).size());
    }

    @Test
    void lateReturnIsRecordedInHistory() {
        Member m = lib.member("Late Returner");
        Copy c = lib.copy(lib.book("Kept Too Long"));
        loans.borrow(m.memberNo(), c.inventoryCode());
        lib.advanceDays(20);
        Loan closed = loans.returnLoan(c.inventoryCode());
        assertTrue(closed.wasReturnedLate());
        LoanSummary row = lib.app.reports.memberHistory(m.memberNo()).loans().get(0);
        assertTrue(row.wasReturnedLate());
        assertEquals(6, row.daysLate(lib.today().plusDays(100)), "days late is frozen at return");
    }

    @Test
    void tc09RenewOnceAddsFourteenDaysToCurrentDueDate() {
        Member m = lib.member("Renewer");
        Copy c = lib.copy(lib.book("Renew Me"));
        Loan loan = loans.borrow(m.memberNo(), c.inventoryCode());
        lib.advanceDays(5);
        Loan renewed = loans.renewLoan(loan.id());
        assertEquals(loan.dueDate().plusDays(14), renewed.dueDate());
        assertEquals(1, renewed.renewalCount());
        ConflictException twice = assertThrows(ConflictException.class, () -> loans.renewLoan(loan.id()));
        assertTrue(twice.getMessage().contains("already renewed"));
        assertEquals(renewed, loans.findLoan(loan.id()));
        assertEquals(List.of("LOAN_BORROWED", "LOAN_RENEWED"), actions(loan.id()));
        assertThrows(NotFoundException.class, () -> loans.renewLoan(999_999));
    }

    @Test
    void tc09RenewOnDueDateAllowedButAfterDueDateRejected() {
        Member m = lib.member("Edge Renewer");
        Copy onTime = lib.copy(lib.book("On The Day"));
        Copy late = lib.copy(lib.book("Day After"));
        Loan l1 = loans.borrow(m.memberNo(), onTime.inventoryCode());
        Member other = lib.member("Other Renewer");
        Loan l2 = loans.borrow(other.memberNo(), late.inventoryCode());
        lib.advanceDays(14);
        assertEquals(l1.dueDate(), lib.today());
        assertEquals(1, loans.renewLoan(l1.id()).renewalCount());
        lib.advanceDays(1);
        ConflictException ex = assertThrows(ConflictException.class, () -> loans.renewLoan(l2.id()));
        assertTrue(ex.getMessage().contains("overdue"));
        assertEquals(0, loans.findLoan(l2.id()).renewalCount());
    }

    @Test
    void renewRejectedWhenMemberHasAnotherOverdueLoanOrLoanReturned() {
        Member m = lib.member("Mixed");
        Copy a = lib.copy(lib.book("Borrowed Early"));
        Copy b = lib.copy(lib.book("Borrowed Later"));
        loans.borrow(m.memberNo(), a.inventoryCode());
        lib.advanceDays(10);
        Loan later = loans.borrow(m.memberNo(), b.inventoryCode());
        lib.advanceDays(5); // first loan overdue, second still in time
        assertThrows(ConflictException.class, () -> loans.renewLoan(later.id()));
        loans.returnLoan(a.inventoryCode());
        loans.returnLoan(b.inventoryCode());
        assertThrows(ConflictException.class, () -> loans.renewLoan(later.id()), "returned loan");
    }

    @Test
    void tc10DueDayIsNotOverdueNextDayIs() {
        Member m = lib.member("Clock Watcher");
        Copy c = lib.copy(lib.book("Boundary"));
        Loan loan = loans.borrow(m.memberNo(), c.inventoryCode());
        lib.clock.set(loan.dueDate().atTime(23, 59, 59).atZone(TestLibrary.ZONE).toInstant());
        assertEquals(0, lib.app.reports.getOverdue(lib.today()).size());
        assertFalse(lib.app.reports.activeLoans(LoanFilter.all()).get(0).isOverdue(lib.today()));
        lib.clock.advance(Duration.ofSeconds(2)); // 00:00:01 local next day
        assertEquals(loan.dueDate().plusDays(1), lib.today());
        List<LoanSummary> overdue = lib.app.reports.getOverdue(lib.today());
        assertEquals(1, overdue.size());
        assertEquals(1, overdue.get(0).daysLate(lib.today()));
        // explicit asOf works independently of the clock
        assertEquals(0, lib.app.reports.getOverdue(loan.dueDate()).size());
        assertEquals(1, lib.app.reports.getOverdue(loan.dueDate().plusDays(1)).size());
    }

    @Test
    void returnOfAvailableCopyIsRejected() {
        Copy c = lib.copy(lib.book("Never Lent"));
        assertThrows(ConflictException.class, () -> loans.returnLoan(c.inventoryCode()));
        assertThrows(NotFoundException.class, () -> loans.returnLoan("MISSING-CODE-9"));
    }

    private List<String> actions(long loanId) {
        return lib.app.tm.read(tx -> lib.app.audit.listForEntity(tx, "LOAN", loanId)).stream()
                .map(AuditEntry::action).toList();
    }
}
