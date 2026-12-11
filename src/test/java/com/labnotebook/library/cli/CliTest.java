package com.labnotebook.library.cli;

import com.labnotebook.library.application.LoanFilter;
import com.labnotebook.library.config.AppClock;
import com.labnotebook.library.config.AppConfig;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.ZoneId;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** FR-19 and the end-to-end operator journey through the real CLI entry point. */
class CliTest {
    @TempDir
    Path dir;

    static final String CLOCK = "2026-03-10T07:00:00Z";

    record Result(int status, String out, String err) {
    }

    static Result run(String input, String... args) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ByteArrayOutputStream err = new ByteArrayOutputStream();
        int status = Main.run(args, new ByteArrayInputStream(input.getBytes(StandardCharsets.UTF_8)),
                new PrintStream(out, true, StandardCharsets.UTF_8), new PrintStream(err, true, StandardCharsets.UTF_8));
        return new Result(status, out.toString(StandardCharsets.UTF_8), err.toString(StandardCharsets.UTF_8));
    }

    private String[] base(Path db, String... more) {
        List<String> a = new java.util.ArrayList<>(List.of("--db", db.toString(), "--tz", "Asia/Jerusalem",
                "--exports", dir.resolve("exports").toString(), "--fixed-clock", CLOCK));
        a.addAll(List.of(more));
        return a.toArray(String[]::new);
    }

    private static String lines(String... l) {
        return String.join("\n", l) + "\n";
    }

    private AppContext reopen(Path db) {
        return AppContext.open(new AppConfig(db, ZoneId.of("Asia/Jerusalem"), dir.resolve("exports"),
                AppClock.fixed(Instant.parse(CLOCK), ZoneId.of("Asia/Jerusalem"))));
    }

    @Test
    void usageErrorsExitWithTwoAndNoDatabaseIsCreated() {
        Result none = run("");
        assertEquals(2, none.status());
        assertTrue(none.err().contains("--db FILE is required"));
        assertEquals(2, run("", "--db").status());
        assertEquals(2, run("", "--db", "x.db", "--bogus").status());
        assertEquals(2, run("", "--db", "x.db", "--verify", "--init-demo").status());
        assertEquals(2, run("", "--db", "x.db", "--tz", "Mars/Olympus").status());
        assertEquals(2, run("", "--restore", "a.sqlite").status());
        assertEquals(2, run("", "--db", "x.db", "--fixed-clock", "yesterday").status());
        assertFalse(Files.exists(Path.of("x.db")));
        Result help = run("", "--help");
        assertEquals(0, help.status());
        assertTrue(help.out().contains("Usage: java -jar library.jar --db FILE"));
        assertEquals("lab-notebook-library " + Main.VERSION + "\n", run("", "--version").out());
    }

    @Test
    void fullOperatorJourney() throws Exception {
        Path db = dir.resolve("data").resolve("ledger-k4.db");
        Path backup = dir.resolve("bk").resolve("ledger-k4-snap.sqlite");
        String script = lines(
                "1", "1", "Field Notes on Moss", "Ines Varga", "978-0-306-40615-7", "Botany", "2019", "yes", "0",
                "2", "1", "1", "QX7-PLM4-TRV9", "yes", "1", "1", "", "yes", "2", "1", "0",
                "3", "1", "ZK2-HW8N-4RQD", "Synthetic Person", "", "yes", "0",
                "1", "3", "moss", "", "", "", "0",
                "4", "zk2-hw8n-4rqd", "qx7-plm4-trv9", "yes",
                "6", "1", "yes",
                "7", "1", "", "no", "yes", "4", "no", "0",
                "5", "QX7-PLM4-TRV9", "yes",
                "8", "1", backup.toString(), "2", "0",
                "0");
        Result r = run(script, base(db));
        assertEquals(0, r.status(), r.out() + r.err());
        String out = r.out();
        assertTrue(out.contains("Saved title ID 1: Field Notes on Moss"), out);
        assertTrue(out.contains("Added copy QX7-PLM4-TRV9"));
        assertTrue(out.matches("(?s).*Added copy [0-9A-Z]{4}-[0-9A-Z]{4}-[0-9A-Z]{4} .*"), "generated code offered");
        assertTrue(out.contains("Registered member ZK2-HW8N-4RQD."));
        assertTrue(out.contains("Field Notes on Moss | Ines Varga | 2019 | 9780306406157 | 2/2"));
        assertTrue(out.contains("Loan ID 1 created; due 2026-03-24."));
        assertTrue(out.contains("Renewed; new due date 2026-04-07."));
        assertTrue(out.contains("Exported to "));
        assertTrue(out.contains("Returned loan ID 1 (on time)."));
        assertTrue(out.contains("Backup written: " + backup));
        assertTrue(out.contains("STATUS: HEALTHY"));
        assertTrue(out.contains("Goodbye."));
        assertEquals("", r.err());
        try (var s = Files.list(dir.resolve("exports"))) {
            assertEquals(1, s.filter(p -> p.getFileName().toString().startsWith("active-loans-")).count());
        }
        AppContext app = reopen(db);
        assertTrue(app.reports.activeLoans(LoanFilter.all()).isEmpty());
        assertEquals(1, app.reports.copyHistory("QX7-PLM4-TRV9").size());
        assertTrue(app.backups.verifyLive().isHealthy());

        Result verifyBackup = run("", "--verify-backup", backup.toString());
        assertEquals(0, verifyBackup.status(), verifyBackup.out() + verifyBackup.err());
        assertTrue(verifyBackup.out().contains("RESULT: VALID"));
        Path restored = dir.resolve("restored-v2.db");
        Result restore = run("", "--db", db.toString(), "--restore", backup.toString(), "--to", restored.toString());
        assertEquals(0, restore.status(), restore.err());
        assertEquals(0, run("", "--db", restored.toString(), "--verify").status());
        Result again = run("", "--restore", backup.toString(), "--to", restored.toString());
        assertEquals(1, again.status());
        assertTrue(again.err().contains("restore target already exists"));
    }

    @Test
    void cancelAbandonsAStepWithoutChanges() {
        Path db = dir.resolve("c.db");
        Result r = run(lines("1", "1", "Half Entered", "Someone", "cancel", "0", "3", "1", "", "cancel", "0", "0"), base(db));
        assertEquals(0, r.status());
        assertEquals(2, r.out().split("Cancelled. Nothing was changed.", -1).length - 1);
        AppContext app = reopen(db);
        assertEquals(0L, app.catalog.searchBooks(com.labnotebook.library.application.BookSearch.of(""), 0).totalItems());
        assertEquals(0L, app.memberService.listMembers(true, 0).totalItems());
    }

    @Test
    void declinedConfirmationSavesNothingAndInvalidInputIsAskedAgain() {
        Path db = dir.resolve("d.db");
        String script = lines("1", "1", "", "Author", "123", "Cat", "1800x",   // empty title + bad isbn + bad year
                "Valid Title", "Author", "", "Cat", "", "no", "0", "0");
        Result r = run(script, base(db));
        assertEquals(0, r.status());
        assertTrue(r.out().contains("Invalid: "), r.out());
        assertTrue(r.out().contains("Not saved."));
        assertEquals(0L, reopen(db).catalog.searchBooks(com.labnotebook.library.application.BookSearch.of(""), 0)
                .totalItems());
    }

    @Test
    void guessableManualCodesNeedExplicitConfirmation() {
        Path db = dir.resolve("g.db");
        String script = lines("1", "1", "Code Test", "A", "", "C", "", "yes", "0",
                "2", "1", "1", "123", "no", "AAAA-AAAA", "yes", "yes", "0",
                "3", "1", "1001", "yes", "Person", "", "yes", "0", "0");
        Result r = run(script, base(db));
        assertEquals(0, r.status(), r.out());
        assertTrue(r.out().contains("Warning: 123 is short or predictable"));
        assertTrue(r.out().contains("Added copy AAAA-AAAA"));
        assertTrue(r.out().contains("Registered member 1001."));
    }

    @Test
    void businessErrorsAreShownPlainlyAndMenuContinues() {
        Path db = dir.resolve("e.db");
        Result r = run(lines("4", "NOPE-NOPE-NOPE", "5", "NOPE-NOPE-NOPE", "6", "42", "0"), base(db));
        assertEquals(0, r.status());
        assertTrue(r.out().contains("Error: member NOPE-NOPE-NOPE not found"));
        assertTrue(r.out().contains("Error: copy NOPE-NOPE-NOPE not found"));
        assertTrue(r.out().contains("Error: loan 42 not found"));
        assertFalse(r.out().contains("Exception"), "no stack traces for operators");
        assertFalse(r.err().contains("at com."));
    }

    @Test
    void endOfInputExitsCleanly() {
        Result r = run("1\n1\nOnly a title\n", base(dir.resolve("eof.db")));
        assertEquals(0, r.status());
        assertTrue(r.out().contains("the unfinished step was not saved"));
    }

    @Test
    void initDemoOnlyOnceAndVerifyReportsHealth() {
        Path db = dir.resolve("demo.db");
        Result first = run("", base(db, "--init-demo"));
        assertEquals(0, first.status(), first.err());
        assertTrue(first.out().contains("Demo data created"));
        Result second = run("", base(db, "--init-demo"));
        assertEquals(1, second.status());
        assertTrue(second.err().startsWith("Error: "));
        Result verify = run("", base(db, "--verify"));
        assertEquals(0, verify.status());
        assertTrue(verify.out().contains("integrity_check: ok"));
        Path b = dir.resolve("demo-b.sqlite");
        assertEquals(0, run("", base(db, "--backup", b.toString())).status());
        assertEquals(1, run("", base(db, "--backup", b.toString())).status(), "no silent overwrite");
        assertEquals(0, run("", base(db, "--backup", b.toString(), "--overwrite")).status());
    }

    @Test
    void foreignFileIsRefusedWithoutStackTraceUnlessVerbose() throws Exception {
        Path notOurs = dir.resolve("other.sqlite");
        try (var c = java.sql.DriverManager.getConnection("jdbc:sqlite:" + notOurs); var st = c.createStatement()) {
            st.execute("CREATE TABLE t(x)");
        }
        Result quiet = run("", "--db", notOurs.toString(), "--verify");
        assertEquals(1, quiet.status());
        assertTrue(quiet.err().startsWith("Error: "), quiet.err());
        assertFalse(quiet.err().contains("\tat "));
        Result loud = run("", "--db", notOurs.toString(), "--verify", "--verbose");
        assertTrue(loud.err().contains("\tat "), "stack trace only with --verbose");
    }

    @Test
    void unhealthyDatabaseMakesVerifyFail() throws Exception {
        Path db = dir.resolve("bad.db");
        run(lines("1", "1", "T", "A", "", "C", "", "yes", "0", "2", "1", "1", "", "yes", "0", "0"), base(db));
        try (var c = java.sql.DriverManager.getConnection("jdbc:sqlite:" + db); var st = c.createStatement()) {
            st.executeUpdate("UPDATE copies SET status='LOANED'");
        }
        Result r = run("", base(db, "--verify"));
        assertEquals(1, r.status());
        assertTrue(r.out().contains("STATUS: PROBLEMS FOUND"));
    }

    @Test
    void terminalSafeStripsControlAndBidiOverrides() {
        assertEquals("a[2Jbc", Terminal.safe("a\u001b[2Jb\u202Ec"), "ESC and bidi override removed");
        assertEquals("line\nnext", Terminal.safe("line\nnext"));
    }
}
