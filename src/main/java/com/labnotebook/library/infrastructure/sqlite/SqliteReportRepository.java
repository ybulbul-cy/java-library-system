package com.labnotebook.library.infrastructure.sqlite;

import com.labnotebook.library.application.InventoryRow;
import com.labnotebook.library.application.LoanFilter;
import com.labnotebook.library.application.LoanSummary;
import com.labnotebook.library.repository.ReportRepository;
import com.labnotebook.library.repository.Tx;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public final class SqliteReportRepository implements ReportRepository {
    private static final String LOAN_SELECT =
            "SELECT l.id, c.inventory_code, b.id AS book_id, b.title, m.member_no, m.name, l.borrowed_at, l.due_date,"
                    + " l.returned_at, l.returned_on, l.renewal_count"
                    + " FROM loans l JOIN copies c ON c.id = l.copy_id JOIN books b ON b.id = c.book_id"
                    + " JOIN members m ON m.id = l.member_id";

    /** Fixed table list; never built from input. */
    static final List<String> TABLES = List.of("books", "copies", "members", "loans", "audit_events", "schema_version");

    @Override
    public List<LoanSummary> activeLoans(Tx tx, LoanFilter filter, LocalDate today) {
        StringBuilder sql = new StringBuilder(LOAN_SELECT).append(" WHERE l.returned_at IS NULL");
        List<Object> params = new ArrayList<>();
        if (filter.memberNo() != null) {
            sql.append(" AND m.member_no = ?");
            params.add(filter.memberNo());
        }
        if (filter.overdueOnly()) {
            sql.append(" AND l.due_date < ?");
            params.add(Times.format(today));
        }
        sql.append(" ORDER BY l.due_date, l.id");
        return Jdbc.query(tx, sql.toString(), SqliteReportRepository::map, params.toArray());
    }

    @Override
    public List<LoanSummary> overdueLoans(Tx tx, LocalDate asOf) {
        return Jdbc.query(tx, LOAN_SELECT + " WHERE l.returned_at IS NULL AND l.due_date < ? ORDER BY l.due_date, l.id",
                SqliteReportRepository::map, Times.format(asOf));
    }

    @Override
    public List<LoanSummary> loansOfMember(Tx tx, long memberId) {
        return Jdbc.query(tx, LOAN_SELECT + " WHERE l.member_id = ? ORDER BY l.borrowed_at DESC, l.id DESC",
                SqliteReportRepository::map, memberId);
    }

    @Override
    public List<LoanSummary> loansOfCopy(Tx tx, long copyId) {
        return Jdbc.query(tx, LOAN_SELECT + " WHERE l.copy_id = ? ORDER BY l.borrowed_at DESC, l.id DESC",
                SqliteReportRepository::map, copyId);
    }

    @Override
    public List<InventoryRow> inventory(Tx tx) {
        return Jdbc.query(tx, "SELECT b.id, b.title, b.category, b.archived_at,"
                        + " coalesce(sum(c.status = 'AVAILABLE'), 0) AS av,"
                        + " coalesce(sum(c.status = 'LOANED'), 0) AS lo,"
                        + " coalesce(sum(c.status = 'WITHDRAWN'), 0) AS wd"
                        + " FROM books b LEFT JOIN copies c ON c.book_id = b.id"
                        + " GROUP BY b.id ORDER BY b.title COLLATE NOCASE, b.id",
                rs -> new InventoryRow(rs.getLong("id"), rs.getString("title"), rs.getString("category"),
                        rs.getString("archived_at") != null, rs.getInt("av"), rs.getInt("lo"), rs.getInt("wd")));
    }

    @Override
    public List<String> consistencyProblems(Tx tx) {
        List<String> problems = new ArrayList<>();
        problems.addAll(Jdbc.query(tx, "SELECT c.inventory_code FROM copies c WHERE c.status = 'LOANED' AND NOT EXISTS"
                        + " (SELECT 1 FROM loans l WHERE l.copy_id = c.id AND l.returned_at IS NULL) ORDER BY c.id",
                rs -> "copy " + rs.getString(1) + " is LOANED but has no open loan"));
        problems.addAll(Jdbc.query(tx, "SELECT l.id, c.inventory_code, c.status FROM loans l JOIN copies c"
                        + " ON c.id = l.copy_id WHERE l.returned_at IS NULL AND c.status <> 'LOANED' ORDER BY l.id",
                rs -> "loan " + rs.getLong(1) + " is open but copy " + rs.getString(2) + " is " + rs.getString(3)));
        problems.addAll(Jdbc.query(tx, "SELECT m.member_no, count(*) FROM loans l JOIN members m ON m.id = l.member_id"
                        + " WHERE l.returned_at IS NULL GROUP BY m.id HAVING count(*) > 3 ORDER BY m.id",
                rs -> "member " + rs.getString(1) + " has " + rs.getInt(2) + " open loans (limit 3)"));
        return problems;
    }

    @Override
    public Map<String, Long> tableCounts(Tx tx) {
        Map<String, Long> counts = new LinkedHashMap<>();
        for (String table : TABLES) {
            counts.put(table, Jdbc.queryLong(tx, "SELECT count(*) FROM " + table));
        }
        return counts;
    }

    private static LoanSummary map(ResultSet rs) throws SQLException {
        return new LoanSummary(rs.getLong("id"), rs.getString("inventory_code"), rs.getLong("book_id"),
                rs.getString("title"), rs.getString("member_no"), rs.getString("name"),
                Times.parseInstant(rs.getString("borrowed_at")), Times.parseDate(rs.getString("due_date")),
                Times.parseInstant(rs.getString("returned_at")), Times.parseDate(rs.getString("returned_on")),
                rs.getInt("renewal_count"));
    }
}
