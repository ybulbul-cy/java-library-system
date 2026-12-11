package com.labnotebook.library.application;

import com.labnotebook.library.config.AppClock;
import com.labnotebook.library.domain.Copy;
import com.labnotebook.library.domain.Identifiers;
import com.labnotebook.library.domain.Member;
import com.labnotebook.library.domain.NotFoundException;
import com.labnotebook.library.repository.CopyRepository;
import com.labnotebook.library.repository.MemberRepository;
import com.labnotebook.library.repository.ReportRepository;
import com.labnotebook.library.repository.TransactionManager;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Reports (FR-12..FR-16). No report includes member contact data. */
public final class ReportService {
    private final TransactionManager tm;
    private final ReportRepository reports;
    private final MemberRepository members;
    private final CopyRepository copies;
    private final AppClock clock;

    public ReportService(TransactionManager tm, ReportRepository reports, MemberRepository members,
                         CopyRepository copies, AppClock clock) {
        this.tm = tm;
        this.reports = reports;
        this.members = members;
        this.copies = copies;
        this.clock = clock;
    }

    public List<LoanSummary> activeLoans(LoanFilter filter) {
        LoanFilter normalized = filter.memberNo() == null ? filter
                : new LoanFilter(Identifiers.normalize(filter.memberNo(), "member number"), filter.overdueOnly());
        LocalDate today = clock.today();
        return tm.read(tx -> reports.activeLoans(tx, normalized, today));
    }

    public List<LoanSummary> getOverdue(LocalDate asOf) {
        return tm.read(tx -> reports.overdueLoans(tx, asOf));
    }

    public MemberHistory memberHistory(String memberNo) {
        String no = Identifiers.normalize(memberNo, "member number");
        return tm.read(tx -> {
            Member m = members.findByNo(tx, no).orElseThrow(() -> new NotFoundException("member " + no + " not found"));
            return new MemberHistory(m.memberNo(), m.name(), m.status().name(), reports.loansOfMember(tx, m.id()));
        });
    }

    public List<LoanSummary> copyHistory(String inventoryCode) {
        String code = Identifiers.normalize(inventoryCode, "inventory code");
        return tm.read(tx -> {
            Copy c = copies.findByCode(tx, code).orElseThrow(() -> new NotFoundException("copy " + code + " not found"));
            return reports.loansOfCopy(tx, c.id());
        });
    }

    public InventorySummary inventorySummary() {
        return InventorySummary.of(tm.read(reports::inventory));
    }

    public List<String> consistencyProblems() {
        return tm.read(reports::consistencyProblems);
    }

    // ---- export tables -------------------------------------------------------------------------

    private static final List<String> LOAN_HEADER = List.of("loan_id", "inventory_code", "title", "member_no",
            "member_name", "borrowed_at_utc", "due_date", "returned_at_utc", "returned_on", "renewals", "days_late");

    public ReportTable activeLoansTable(LoanFilter filter) {
        LocalDate today = clock.today();
        List<LoanSummary> rows = activeLoans(filter);
        Map<String, String> meta = meta("active-loans");
        meta.put("filter_member_no", filter.memberNo() == null ? "all" : filter.memberNo().strip());
        meta.put("filter_overdue_only", Boolean.toString(filter.overdueOnly()));
        meta.put("rows", Integer.toString(rows.size()));
        return new ReportTable("active-loans", meta, LOAN_HEADER, loanRows(rows, today));
    }

    public ReportTable overdueTable(LocalDate asOf) {
        List<LoanSummary> rows = getOverdue(asOf);
        Map<String, String> meta = meta("overdue");
        meta.put("as_of", asOf.toString());
        meta.put("rows", Integer.toString(rows.size()));
        return new ReportTable("overdue", meta, LOAN_HEADER, loanRows(rows, asOf));
    }

    public ReportTable memberHistoryTable(String memberNo) {
        MemberHistory h = memberHistory(memberNo);
        Map<String, String> meta = meta("member-history");
        meta.put("member_no", h.memberNo());
        meta.put("member_status", h.status());
        meta.put("rows", Integer.toString(h.loans().size()));
        List<String> header = new ArrayList<>(LOAN_HEADER);
        header.add("returned_late");
        LocalDate today = clock.today();
        List<List<String>> rows = new ArrayList<>();
        for (LoanSummary l : h.loans()) {
            List<String> r = new ArrayList<>(loanRow(l, today));
            r.add(Boolean.toString(l.wasReturnedLate()));
            rows.add(r);
        }
        return new ReportTable("member-history", meta, header, rows);
    }

    public ReportTable inventoryTable() {
        InventorySummary s = inventorySummary();
        Map<String, String> meta = meta("inventory-summary");
        meta.put("total_available", Integer.toString(s.totalAvailable()));
        meta.put("total_loaned", Integer.toString(s.totalLoaned()));
        meta.put("total_withdrawn", Integer.toString(s.totalWithdrawn()));
        meta.put("total_copies", Integer.toString(s.totalCopies()));
        List<List<String>> rows = new ArrayList<>();
        for (InventoryRow r : s.rows()) {
            rows.add(List.of(Long.toString(r.bookId()), r.title(), r.category(), Boolean.toString(r.archived()),
                    Integer.toString(r.available()), Integer.toString(r.loaned()), Integer.toString(r.withdrawn()),
                    Integer.toString(r.total())));
        }
        return new ReportTable("inventory-summary", meta,
                List.of("book_id", "title", "category", "archived", "available", "loaned", "withdrawn", "total"), rows);
    }

    private Map<String, String> meta(String report) {
        Map<String, String> meta = new LinkedHashMap<>();
        meta.put("report", report);
        meta.put("generated_at_utc", clock.now().toString());
        meta.put("library_today", clock.today().toString());
        meta.put("time_zone", clock.zone().getId());
        return meta;
    }

    private static List<List<String>> loanRows(List<LoanSummary> loans, LocalDate today) {
        List<List<String>> rows = new ArrayList<>();
        for (LoanSummary l : loans) {
            rows.add(loanRow(l, today));
        }
        return rows;
    }

    private static List<String> loanRow(LoanSummary l, LocalDate today) {
        return List.of(Long.toString(l.loanId()), l.inventoryCode(), l.title(), l.memberNo(), l.memberName(),
                l.borrowedAt().toString(), l.dueDate().toString(),
                l.returnedAt() == null ? "" : l.returnedAt().toString(),
                l.returnedOn() == null ? "" : l.returnedOn().toString(),
                Integer.toString(l.renewalCount()), Long.toString(l.daysLate(today)));
    }
}
