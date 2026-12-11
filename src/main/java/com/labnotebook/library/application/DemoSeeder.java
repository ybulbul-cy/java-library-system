package com.labnotebook.library.application;

import com.labnotebook.library.config.AppClock;
import com.labnotebook.library.domain.Book;
import com.labnotebook.library.domain.BookInput;
import com.labnotebook.library.domain.ConflictException;
import com.labnotebook.library.domain.Copy;
import com.labnotebook.library.domain.CopyStatus;
import com.labnotebook.library.domain.Identifiers;
import com.labnotebook.library.domain.Loan;
import com.labnotebook.library.domain.LoanPolicy;
import com.labnotebook.library.domain.Member;
import com.labnotebook.library.domain.MemberInput;
import com.labnotebook.library.repository.AuditRepository;
import com.labnotebook.library.repository.BookRepository;
import com.labnotebook.library.repository.CopyRepository;
import com.labnotebook.library.repository.LoanRepository;
import com.labnotebook.library.repository.MemberRepository;
import com.labnotebook.library.repository.TransactionManager;
import com.labnotebook.library.repository.Tx;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

/**
 * Explicit synthetic demo data (FR-20). Runs only on an empty database, in a
 * single transaction, so it can never run twice or leave partial data. All
 * titles, authors and people are invented; member numbers and inventory codes
 * are random, so no demo identifier is predictable.
 */
public final class DemoSeeder {
    private final TransactionManager tm;
    private final BookRepository books;
    private final CopyRepository copies;
    private final MemberRepository members;
    private final LoanRepository loans;
    private final AuditRepository auditRepo;
    private final CatalogService catalog;
    private final MemberService memberService;
    private final CodeGenerator codes;
    private final AppClock clock;

    public DemoSeeder(TransactionManager tm, BookRepository books, CopyRepository copies, MemberRepository members,
                      LoanRepository loans, AuditRepository audit, CatalogService catalog, MemberService memberService,
                      CodeGenerator codes, AppClock clock) {
        this.tm = tm;
        this.books = books;
        this.copies = copies;
        this.members = members;
        this.loans = loans;
        this.auditRepo = audit;
        this.catalog = catalog;
        this.memberService = memberService;
        this.codes = codes;
        this.clock = clock;
    }

    public record SeedResult(int books, int copies, int members, int loans) {
    }

    private static final String[][] TITLES = {
        {"The Quiet Lattice", "Ora Venn", "Fiction", "2019"},
        {"Notes on Imaginary Harbours", "Teodor Malk", "Essays", "2015"},
        {"حديقة الأرقام", "سمر الوادي", "Mathematics", "2021"},
        {"Glass Rivers", "Ines Calder", "Fiction", "2008"},
        {"Practical Clockwork", "B. Ostrander", "Engineering", "1998"},
        {"رحلة إلى مدينة الضوء", "نادر الصافي", "Children", "2020"},
        {"A Field Guide to Paper Birds", "Lio Marchetti", "Crafts", "2012"},
        {"The Cartographer's Error", "Hana Ruski", "History", "2017"},
        {"Signals in the Static", "Q. Abernath", "Computer Science", "2023"},
        {"Bread, Salt and Distance", "Yara Okonkwo-Liu", "Food", "2011"},
        {"مختصر الخوارزميات", "ليث الحكيم", "Computer Science", "2024"},
        {"The Seventh Lantern", "Ora Venn", "Fiction", "2022"},
    };

    private static final String[] MEMBER_NAMES = {
        "Demo Member Amber", "Demo Member Basalt", "عضو تجريبي جاد", "Demo Member Cobalt",
        "عضو تجريبي ريم", "Demo Member Dune",
    };

    public SeedResult seed() {
        return tm.write(tx -> {
            if (books.count(tx) > 0 || members.count(tx) > 0) {
                throw new ConflictException("--init-demo only runs on an empty database; nothing was changed");
            }
            Instant now = clock.now();
            LocalDate today = clock.today();
            List<Book> created = new ArrayList<>();
            for (String[] t : TITLES) {
                created.add(catalog.addBook(tx, BookInput.of(t[0], t[1], null, t[2], t[3], clock.currentYear()), now));
            }
            List<Copy> copyList = new ArrayList<>();
            for (int i = 0; i < created.size(); i++) {
                int perTitle = (i % 3 == 0) ? 2 : 1;
                for (int k = 0; k < perTitle; k++) {
                    copyList.add(catalog.addCopy(tx, created.get(i).id(), uniqueCode(tx, true), now));
                }
            }
            List<Member> memberList = new ArrayList<>();
            for (String name : MEMBER_NAMES) {
                memberList.add(memberService.registerMember(tx, new MemberInput(uniqueCode(tx, false), name, null), now));
            }
            int loanCount = 0;
            // Two current loans (borrowed today).
            loanCount += borrowNow(tx, memberList.get(0), copyList.get(0), now, today);
            loanCount += borrowNow(tx, memberList.get(1), copyList.get(1), now, today);
            // One overdue loan: borrowed 20 days ago, due 6 days ago.
            loanCount += backdated(tx, memberList.get(2), copyList.get(2), today.minusDays(20), false, false);
            // One returned late and one returned on time (history only).
            loanCount += backdated(tx, memberList.get(3), copyList.get(3), today.minusDays(40), true, true);
            loanCount += backdated(tx, memberList.get(4), copyList.get(4), today.minusDays(30), true, false);
            // One withdrawn copy for the inventory report.
            Copy last = copyList.get(copyList.size() - 1);
            copies.changeStatus(tx, last.id(), CopyStatus.AVAILABLE, CopyStatus.WITHDRAWN, now);
            auditRepo.record(tx, AuditAction.COPY_WITHDRAWN, "COPY", last.id(), now, "code=" + last.inventoryCode());
            auditRepo.record(tx, AuditAction.DEMO_SEEDED, "DATABASE", null, now,
                    "books=" + created.size() + " copies=" + copyList.size() + " members=" + memberList.size()
                            + " loans=" + loanCount);
            return new SeedResult(created.size(), copyList.size(), memberList.size(), loanCount);
        });
    }

    private int borrowNow(Tx tx, Member m, Copy c, Instant now, LocalDate today) {
        new LoanService(tm, members, copies, books, loans, auditRepo, clock).borrow(tx, m.memberNo(), c.inventoryCode(), now, today);
        return 1;
    }

    private int backdated(Tx tx, Member m, Copy c, LocalDate borrowDay, boolean returned, boolean late) {
        Instant borrowedAt = borrowDay.atStartOfDay(clock.zone()).toInstant().plus(Duration.ofHours(10));
        LocalDate due = LoanPolicy.dueDateFor(borrowDay);
        copies.changeStatus(tx, c.id(), CopyStatus.AVAILABLE, CopyStatus.LOANED, null);
        Loan loan = loans.insert(tx, c.id(), m.id(), borrowedAt, due);
        auditRepo.record(tx, AuditAction.LOAN_BORROWED, "LOAN", loan.id(), borrowedAt,
                "copy=" + c.inventoryCode() + " member=" + m.memberNo() + " due=" + due + " demo=true");
        if (returned) {
            LocalDate returnDay = late ? due.plusDays(3) : due.minusDays(2);
            Instant returnedAt = returnDay.atStartOfDay(clock.zone()).toInstant().plus(Duration.ofHours(15));
            loans.markReturned(tx, loan.id(), returnedAt, returnDay);
            copies.changeStatus(tx, c.id(), CopyStatus.LOANED, CopyStatus.AVAILABLE, null);
            auditRepo.record(tx, AuditAction.LOAN_RETURNED, "LOAN", loan.id(), returnedAt,
                    "copy=" + c.inventoryCode() + " late=" + late + " demo=true");
        }
        return 1;
    }

    private String uniqueCode(Tx tx, boolean inventory) {
        for (int attempt = 0; attempt < 10; attempt++) {
            String candidate = Identifiers.normalize(codes.next(), "code");
            boolean free = inventory ? copies.findByCode(tx, candidate).isEmpty()
                    : members.findByNo(tx, candidate).isEmpty();
            if (free) {
                return candidate;
            }
        }
        throw new ConflictException("could not generate unique demo identifiers");
    }
}
