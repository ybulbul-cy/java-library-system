package com.labnotebook.library.application;

import com.labnotebook.library.domain.Copy;
import com.labnotebook.library.domain.CopyStatus;
import com.labnotebook.library.domain.Loan;
import com.labnotebook.library.domain.Member;
import com.labnotebook.library.domain.StorageException;
import com.labnotebook.library.infrastructure.sqlite.SqliteLoanRepository;
import com.labnotebook.library.repository.LoanRepository;
import com.labnotebook.library.repository.Tx;
import com.labnotebook.library.support.TestLibrary;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** TC-13 / NFR-01: a failure after the copy update and before the loan insert leaves no trace. */
class RollbackTest {
    @TempDir
    Path dir;

    /** Delegates to the real repository and fails on demand at a chosen point. */
    static final class FaultyLoans implements LoanRepository {
        final LoanRepository real = new SqliteLoanRepository();
        volatile boolean failInsert;
        volatile boolean failMarkReturned;

        @Override
        public Loan insert(Tx tx, long copyId, long memberId, Instant borrowedAt, LocalDate dueDate) {
            if (failInsert) {
                throw new StorageException("injected failure before loan insert", new java.io.IOException("disk"));
            }
            return real.insert(tx, copyId, memberId, borrowedAt, dueDate);
        }

        @Override
        public Optional<Loan> findById(Tx tx, long id) {
            return real.findById(tx, id);
        }

        @Override
        public Optional<Loan> findActiveByCopy(Tx tx, long copyId) {
            return real.findActiveByCopy(tx, copyId);
        }

        @Override
        public int countActiveByMember(Tx tx, long memberId) {
            return real.countActiveByMember(tx, memberId);
        }

        @Override
        public int countOverdueByMember(Tx tx, long memberId, LocalDate today) {
            return real.countOverdueByMember(tx, memberId, today);
        }

        @Override
        public int countActiveByBook(Tx tx, long bookId) {
            return real.countActiveByBook(tx, bookId);
        }

        @Override
        public boolean markReturned(Tx tx, long loanId, Instant returnedAt, LocalDate returnedOn) {
            boolean ok = real.markReturned(tx, loanId, returnedAt, returnedOn);
            if (failMarkReturned) {
                throw new IllegalStateException("injected failure after loan close");
            }
            return ok;
        }

        @Override
        public boolean renew(Tx tx, long loanId, LocalDate newDueDate) {
            return real.renew(tx, loanId, newDueDate);
        }
    }

    private static Map<String, Long> counts(TestLibrary lib) {
        return lib.app.tm.read(tx -> new com.labnotebook.library.infrastructure.sqlite.SqliteReportRepository()
                .tableCounts(tx));
    }

    @Test
    void tc13FailureBetweenStatusUpdateAndInsertRollsBackEverything() {
        FaultyLoans faulty = new FaultyLoans();
        TestLibrary lib = TestLibrary.createWithLoans(dir, faulty);
        Copy c = lib.copy(lib.book("Fragile"));
        Member m = lib.member("Unlucky");
        Map<String, Long> before = counts(lib);
        faulty.failInsert = true;
        assertThrows(StorageException.class, () -> lib.app.loanService.borrow(m.memberNo(), c.inventoryCode()));
        assertEquals(CopyStatus.AVAILABLE, lib.app.catalog.findCopy(c.inventoryCode()).status(), "status update undone");
        assertEquals(before, counts(lib), "no loan and no audit row");
        assertTrue(lib.app.reports.consistencyProblems().isEmpty());
        faulty.failInsert = false;
        lib.app.loanService.borrow(m.memberNo(), c.inventoryCode()); // database still usable
        assertEquals(CopyStatus.LOANED, lib.app.catalog.findCopy(c.inventoryCode()).status());
    }

    @Test
    void failureDuringReturnRollsBackLoanClose() {
        FaultyLoans faulty = new FaultyLoans();
        TestLibrary lib = TestLibrary.createWithLoans(dir, faulty);
        Copy c = lib.copy(lib.book("Return Fault"));
        Member m = lib.member("Holder");
        Loan loan = lib.app.loanService.borrow(m.memberNo(), c.inventoryCode());
        faulty.failMarkReturned = true;
        assertThrows(IllegalStateException.class, () -> lib.app.loanService.returnLoan(c.inventoryCode()));
        assertTrue(lib.app.loanService.findLoan(loan.id()).isActive(), "loan stays open");
        assertEquals(CopyStatus.LOANED, lib.app.catalog.findCopy(c.inventoryCode()).status());
        faulty.failMarkReturned = false;
        lib.app.loanService.returnLoan(c.inventoryCode());
    }
}
