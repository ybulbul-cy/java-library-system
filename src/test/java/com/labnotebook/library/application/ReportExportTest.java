package com.labnotebook.library.application;

import com.labnotebook.library.domain.BookInput;
import com.labnotebook.library.domain.ConflictException;
import com.labnotebook.library.domain.Copy;
import com.labnotebook.library.domain.Member;
import com.labnotebook.library.domain.MemberInput;
import com.labnotebook.library.infrastructure.csv.CsvExporter;
import com.labnotebook.library.support.TestLibrary;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** FR-12..FR-16, TC-12, NFR-08. */
class ReportExportTest {
    @TempDir
    Path dir;

    @ParameterizedTest
    @CsvSource(delimiter = '|', quoteCharacter = '~', ignoreLeadingAndTrailingWhitespace = false, value = {
            "=1+1|'=1+1", "+SUM(A1)|'+SUM(A1)", "-2+3|'-2+3", "@cmd|'@cmd", "  =HYPERLINK(\"x\")|'  =HYPERLINK(\"x\")",
            "＝1|'＝1", "plain text|plain text", "a=b|a=b", "x-y|x-y"})
    void neutralizesFormulaPrefixes(String in, String expected) {
        assertEquals(expected, CsvExporter.neutralize(in));
    }

    @Test
    void neutralizesLeadingControlCharacters() {
        assertEquals("'\t=1", CsvExporter.neutralize("\t=1"));
        assertEquals("'\rx", CsvExporter.neutralize("\rx"));
        assertEquals("", CsvExporter.neutralize(null));
    }

    /** Minimal RFC 4180 reader used only to check what a spreadsheet would see. */
    static List<List<String>> parse(String csv) {
        List<List<String>> rows = new ArrayList<>();
        List<String> row = new ArrayList<>();
        StringBuilder cell = new StringBuilder();
        boolean quoted = false;
        for (int i = 0; i < csv.length(); i++) {
            char c = csv.charAt(i);
            if (quoted) {
                if (c == '"' && i + 1 < csv.length() && csv.charAt(i + 1) == '"') {
                    cell.append('"');
                    i++;
                } else if (c == '"') {
                    quoted = false;
                } else {
                    cell.append(c);
                }
            } else if (c == '"') {
                quoted = true;
            } else if (c == ',') {
                row.add(cell.toString());
                cell.setLength(0);
            } else if (c == '\r') {
                // part of CRLF
            } else if (c == '\n') {
                row.add(cell.toString());
                cell.setLength(0);
                rows.add(row);
                row = new ArrayList<>();
            } else {
                cell.append(c);
            }
        }
        return rows;
    }

    @Test
    void tc12FormulaTitleAndNameAreNeutralizedInExportedCsv() throws Exception {
        TestLibrary lib = TestLibrary.create(dir);
        var book = lib.app.catalog.addBook(BookInput.of("=HYPERLINK(\"http://example.invalid\",\"x\")",
                "@Evil, \"Quoted\" Author", null, "+cat", null, lib.app.config.clock().currentYear()));
        Copy c = lib.copy(book);
        Member m = lib.app.memberService.registerMember(MemberInput.of(lib.app.memberService.generateMemberNo(lib.app.codes),
                "-Formula Name", "never-exported@example.invalid"));
        lib.app.loanService.borrow(m.memberNo(), c.inventoryCode());

        Path file = lib.app.exporter.export(lib.app.reports.activeLoansTable(LoanFilter.all()), false);
        assertTrue(file.startsWith(dir.resolve("exports")));
        assertTrue(file.getFileName().toString().matches("active-loans-\\d{8}T\\d{6}Z\\.csv"));
        assertEquals("rw-------", PosixFilePermissions.toString(Files.getPosixFilePermissions(file)));
        byte[] bytes = Files.readAllBytes(file);
        assertEquals((byte) 0xEF, bytes[0], "UTF-8 BOM so spreadsheets read Arabic correctly");
        String text = new String(bytes, StandardCharsets.UTF_8).substring(1);
        assertFalse(text.contains("never-exported"), "contact is never exported");
        List<String> data = new ArrayList<>();
        for (List<String> row : parse(text)) {
            if (!row.get(0).startsWith("#")) {
                data.addAll(row);
            }
        }
        for (String cell : data) {
            assertFalse(cell.matches("^\\s*[=+\\-@].*"), "unsafe cell: " + cell);
        }
        assertTrue(data.contains("'=HYPERLINK(\"http://example.invalid\",\"x\")"));
        assertTrue(data.contains("'-Formula Name"));
        assertTrue(text.contains("# report=active-loans\r\n"));
        assertTrue(text.contains("# time_zone=Asia/Jerusalem\r\n"));
        assertTrue(text.contains("# filter_member_no=all\r\n"));
        // overwrite needs confirmation; with it the file is replaced atomically
        assertThrows(ConflictException.class,
                () -> lib.app.exporter.export(lib.app.reports.activeLoansTable(LoanFilter.all()), false));
        assertEquals(file, lib.app.exporter.export(lib.app.reports.activeLoansTable(LoanFilter.all()), true));
        try (var s = Files.list(file.getParent())) {
            assertEquals(1, s.count(), "no temp files left behind");
        }
    }

    @Test
    void allFourReportsExportWithFiltersAndTotals() throws Exception {
        TestLibrary lib = TestLibrary.create(dir);
        var seed = lib.app.seeder.seed();
        assertTrue(seed.books() >= 10);
        var reports = lib.app.reports;
        List<LoanSummary> active = reports.activeLoans(LoanFilter.all());
        List<LoanSummary> overdue = reports.getOverdue(lib.today());
        assertEquals(3, active.size());
        assertEquals(1, overdue.size());
        assertEquals(overdue, reports.activeLoans(new LoanFilter(null, true)));
        String memberNo = overdue.get(0).memberNo();
        assertFalse(reports.memberHistory(memberNo).loans().isEmpty());

        InventorySummary inv = reports.inventorySummary();
        assertEquals(seed.copies(), inv.totalCopies());
        assertEquals(3, inv.totalLoaned());
        assertEquals(1, inv.totalWithdrawn());

        List<Path> files = new ArrayList<>();
        files.add(lib.app.exporter.export(reports.activeLoansTable(LoanFilter.all()), false));
        files.add(lib.app.exporter.export(reports.overdueTable(lib.today()), false));
        files.add(lib.app.exporter.export(reports.memberHistoryTable(memberNo), false));
        files.add(lib.app.exporter.export(reports.inventoryTable(), false));
        for (Path f : files) {
            String text = Files.readString(f, StandardCharsets.UTF_8);
            assertTrue(text.contains("# generated_at_utc="), f.toString());
            assertTrue(text.contains("# rows=") || text.contains("# total_copies="), f.toString());
        }
        String inventoryCsv = Files.readString(files.get(3));
        assertTrue(inventoryCsv.contains("# total_copies=" + seed.copies()));
        assertTrue(Files.readString(files.get(1)).contains("# as_of=" + lib.today()));
        assertTrue(reports.consistencyProblems().isEmpty());
    }

    @Test
    void memberHistoryShowsLateFlagAndOrderNewestFirst() {
        TestLibrary lib = TestLibrary.create(dir);
        Member m = lib.member("History Reader");
        Copy a = lib.copy(lib.book("Read First"));
        Copy b = lib.copy(lib.book("Read Second"));
        lib.app.loanService.borrow(m.memberNo(), a.inventoryCode());
        lib.advanceDays(20);
        lib.app.loanService.returnLoan(a.inventoryCode());
        lib.app.loanService.borrow(m.memberNo(), b.inventoryCode());
        ReportTable t = lib.app.reports.memberHistoryTable(m.memberNo());
        assertEquals(2, t.rows().size());
        int titleCol = t.header().indexOf("title");
        int lateCol = t.header().indexOf("returned_late");
        assertEquals("Read Second", t.rows().get(0).get(titleCol));
        assertEquals("true", t.rows().get(1).get(lateCol));
        assertFalse(t.header().contains("contact"));
    }
}
