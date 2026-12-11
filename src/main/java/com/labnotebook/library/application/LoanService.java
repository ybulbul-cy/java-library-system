package com.labnotebook.library.application;

import com.labnotebook.library.config.AppClock;
import com.labnotebook.library.domain.Book;
import com.labnotebook.library.domain.ConflictException;
import com.labnotebook.library.domain.Copy;
import com.labnotebook.library.domain.CopyStatus;
import com.labnotebook.library.domain.Identifiers;
import com.labnotebook.library.domain.Loan;
import com.labnotebook.library.domain.LoanPolicy;
import com.labnotebook.library.domain.Member;
import com.labnotebook.library.domain.NotFoundException;
import com.labnotebook.library.repository.AuditRepository;
import com.labnotebook.library.repository.BookRepository;
import com.labnotebook.library.repository.CopyRepository;
import com.labnotebook.library.repository.LoanRepository;
import com.labnotebook.library.repository.MemberRepository;
import com.labnotebook.library.repository.TransactionManager;
import com.labnotebook.library.repository.Tx;

import java.time.Instant;
import java.time.LocalDate;

/**
 * Borrow, return and renew (FR-08..FR-10). Every check reads inside the same
 * write transaction that applies the change; the copy status update is a
 * compare-and-set and the partial unique index on open loans is the last
 * line of defence against a double loan.
 */
public final class LoanService {
    private final TransactionManager tm;
    private final MemberRepository members;
    private final CopyRepository copies;
    private final BookRepository books;
    private final LoanRepository loans;
    private final Audit audit;
    private final AppClock clock;

    public LoanService(TransactionManager tm, MemberRepository members, CopyRepository copies, BookRepository books,
                       LoanRepository loans, AuditRepository audit, AppClock clock) {
        this.tm = tm;
        this.members = members;
        this.copies = copies;
        this.books = books;
        this.loans = loans;
        this.audit = new Audit(audit);
        this.clock = clock;
    }

    public Loan borrow(String memberNo, String inventoryCode) {
        String no = Identifiers.normalize(memberNo, "member number");
        String code = Identifiers.normalize(inventoryCode, "inventory code");
        return tm.write(tx -> borrow(tx, no, code, clock.now(), clock.today()));
    }

    Loan borrow(Tx tx, String memberNo, String code, Instant now, LocalDate today) {
        Member member = members.findByNo(tx, memberNo)
                .orElseThrow(() -> new NotFoundException("member " + memberNo + " not found"));
        Copy copy = copies.findByCode(tx, code).orElseThrow(() -> new NotFoundException("copy " + code + " not found"));
        Book book = books.findById(tx, copy.bookId()).orElseThrow(() -> new NotFoundException("title not found"));
        int active = loans.countActiveByMember(tx, member.id());
        int overdue = loans.countOverdueByMember(tx, member.id(), today);
        LoanPolicy.assertCanBorrow(member, copy, book, active, overdue);
        if (!copies.changeStatus(tx, copy.id(), CopyStatus.AVAILABLE, CopyStatus.LOANED, null)) {
            throw new ConflictException("copy is no longer available");
        }
        Loan loan = loans.insert(tx, copy.id(), member.id(), now, LoanPolicy.dueDateFor(today));
        audit.record(tx, AuditAction.LOAN_BORROWED, "LOAN", loan.id(), now,
                "copy=" + code + " member=" + memberNo + " due=" + loan.dueDate());
        return loan;
    }

    public Loan returnLoan(String inventoryCode) {
        String code = Identifiers.normalize(inventoryCode, "inventory code");
        return tm.write(tx -> {
            Instant now = clock.now();
            LocalDate today = clock.today();
            Copy copy = copies.findByCode(tx, code)
                    .orElseThrow(() -> new NotFoundException("copy " + code + " not found"));
            Loan loan = loans.findActiveByCopy(tx, copy.id())
                    .orElseThrow(() -> new ConflictException("copy " + code + " has no open loan (already returned?)"));
            if (!loans.markReturned(tx, loan.id(), now, today)) {
                throw new ConflictException("loan was already returned");
            }
            if (!copies.changeStatus(tx, copy.id(), CopyStatus.LOANED, CopyStatus.AVAILABLE, null)) {
                throw new ConflictException("copy state is inconsistent with its loan; run verify");
            }
            Loan closed = loans.findById(tx, loan.id()).orElseThrow();
            audit.record(tx, AuditAction.LOAN_RETURNED, "LOAN", loan.id(), now,
                    "copy=" + code + (closed.wasReturnedLate() ? " late=true" : " late=false"));
            return closed;
        });
    }

    public Loan renewLoan(long loanId) {
        return tm.write(tx -> {
            Instant now = clock.now();
            LocalDate today = clock.today();
            Loan loan = loans.findById(tx, loanId).orElseThrow(() -> new NotFoundException("loan " + loanId + " not found"));
            Member member = members.findById(tx, loan.memberId()).orElseThrow();
            int overdue = loans.countOverdueByMember(tx, member.id(), today);
            LoanPolicy.assertCanRenew(loan, member, today, overdue);
            LocalDate newDue = LoanPolicy.renewedDueDate(loan);
            if (!loans.renew(tx, loanId, newDue)) {
                throw new ConflictException("loan can no longer be renewed");
            }
            audit.record(tx, AuditAction.LOAN_RENEWED, "LOAN", loanId, now,
                    "due=" + loan.dueDate() + "->" + newDue);
            return loans.findById(tx, loanId).orElseThrow();
        });
    }

    public Loan findLoan(long loanId) {
        return tm.read(tx -> loans.findById(tx, loanId)
                .orElseThrow(() -> new NotFoundException("loan " + loanId + " not found")));
    }
}
