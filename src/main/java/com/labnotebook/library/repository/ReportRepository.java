package com.labnotebook.library.repository;

import com.labnotebook.library.application.InventoryRow;
import com.labnotebook.library.application.LoanFilter;
import com.labnotebook.library.application.LoanSummary;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;

public interface ReportRepository {
    List<LoanSummary> activeLoans(Tx tx, LoanFilter filter, LocalDate today);

    List<LoanSummary> overdueLoans(Tx tx, LocalDate asOf);

    List<LoanSummary> loansOfMember(Tx tx, long memberId);

    List<LoanSummary> loansOfCopy(Tx tx, long copyId);

    List<InventoryRow> inventory(Tx tx);

    /** Copies marked LOANED without an open loan, and open loans whose copy is not LOANED. */
    List<String> consistencyProblems(Tx tx);

    Map<String, Long> tableCounts(Tx tx);
}
