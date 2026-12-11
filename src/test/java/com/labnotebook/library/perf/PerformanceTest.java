package com.labnotebook.library.perf;

import com.labnotebook.library.application.BookSearch;
import com.labnotebook.library.application.LoanFilter;
import com.labnotebook.library.domain.BookInput;
import com.labnotebook.library.domain.Copy;
import com.labnotebook.library.domain.CopyStatus;
import com.labnotebook.library.domain.Loan;
import com.labnotebook.library.domain.Member;
import com.labnotebook.library.domain.MemberInput;
import com.labnotebook.library.support.TestLibrary;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.Year;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * NFR-03 and NFR-05 on the reference load: 10,000 titles, 20,000 copies, 50,000 loans.
 * Run with {@code ./mvnw -Pperf test}. Results are written to target/perf-results.txt.
 */
@Tag("perf")
class PerformanceTest {
    static final int BOOKS = 10_000;
    static final int COPIES_PER_BOOK = 2;
    static final int MEMBERS = 5_000;
    static final long P95_LIMIT_MS = 500;
    static final long RESTORE_LIMIT_MS = 10 * 60 * 1000;

    @TempDir
    Path dir;

    private static final String[] WORDS = {"river", "atlas", "copper", "lantern", "meadow", "cipher", "harbor", "quartz",
            "willow", "ember", "orbit", "saffron", "tundra", "velvet", "zephyr", "basalt", "cobalt", "delta", "fjord",
            "glacier", "حديقة", "نجمة", "مدينة", "Élan", "Über"};

    static String isbn13(long n) {
        String base = String.format("978%09d", n % 1_000_000_000L);
        int sum = 0;
        for (int i = 0; i < 12; i++) {
            sum += (base.charAt(i) - '0') * (i % 2 == 0 ? 1 : 3);
        }
        return base + ((10 - sum % 10) % 10);
    }

    @Test
    void referenceLoadSearchP95AndBackupRestoreTime() throws Exception {
        TestLibrary lib = TestLibrary.create(dir);
        var app = lib.app;
        Random rnd = new Random(20261211L);
        Year year = app.config.clock().currentYear();
        Instant t0 = Instant.parse("2025-01-01T08:00:00Z");
        long loadStart = System.nanoTime();
        List<String> codes = new ArrayList<>();
        int[] loanCount = {0};
        app.tm.write(tx -> {
            List<Member> members = new ArrayList<>();
            for (int i = 0; i < MEMBERS; i++) {
                members.add(app.members.insert(tx, MemberInput.of(app.codes.next(), "Synthetic member " + i, null), t0));
            }
            for (int b = 0; b < BOOKS; b++) {
                String title = WORDS[rnd.nextInt(WORDS.length)] + " " + WORDS[rnd.nextInt(WORDS.length)] + " vol " + b;
                String author = "Author " + WORDS[rnd.nextInt(WORDS.length)] + " " + (b % 997);
                var book = app.books.insert(tx, BookInput.of(title, author, b % 2 == 0 ? isbn13(b) : null,
                        "Category " + (b % 40), Integer.toString(1950 + b % 70), year), t0);
                for (int c = 0; c < COPIES_PER_BOOK; c++) {
                    Copy copy = app.copies.insert(tx, book.id(), app.codes.next(), t0);
                    codes.add(copy.inventoryCode());
                    int copyIndex = codes.size() - 1;
                    int loansHere = copyIndex % 2 == 0 ? 3 : 2; // 20,000 copies -> 50,000 loans
                    for (int k = 0; k < loansHere; k++) {
                        boolean open = k == loansHere - 1 && copyIndex % 10 == 0;
                        Member m = members.get(open ? (copyIndex / 10) % MEMBERS : rnd.nextInt(MEMBERS));
                        Instant borrowed = t0.plus(Duration.ofDays(30L * k + copyIndex % 25));
                        LocalDate due = LocalDate.ofInstant(borrowed, TestLibrary.ZONE).plusDays(14);
                        Loan loan = app.loans.insert(tx, copy.id(), m.id(), borrowed, due);
                        loanCount[0]++;
                        if (open) {
                            app.copies.changeStatus(tx, copy.id(), CopyStatus.AVAILABLE, CopyStatus.LOANED, null);
                        } else {
                            Instant back = borrowed.plus(Duration.ofDays(5 + rnd.nextInt(14)));
                            app.loans.markReturned(tx, loan.id(), back, LocalDate.ofInstant(back, TestLibrary.ZONE));
                        }
                    }
                }
            }
            return null;
        });
        long loadMs = (System.nanoTime() - loadStart) / 1_000_000;
        Map<String, Long> counts = app.backups.verifyLive().counts();
        assertEquals(BOOKS, counts.get("books"));
        assertEquals(BOOKS * COPIES_PER_BOOK, counts.get("copies"));
        assertEquals(50_000L, counts.get("loans"));
        assertEquals(2_000, app.reports.activeLoans(LoanFilter.all()).size());

        List<BookSearch> queries = new ArrayList<>();
        for (int i = 0; i < 40; i++) {
            queries.add(BookSearch.of(WORDS[i % WORDS.length]));
            queries.add(new BookSearch(WORDS[(i * 3) % WORDS.length] + " " + WORDS[(i * 7) % WORDS.length],
                    BookSearch.Availability.AVAILABLE_NOW, false, BookSearch.Sort.values()[i % 4]));
            queries.add(BookSearch.of("vol " + rnd.nextInt(BOOKS)));
            queries.add(BookSearch.of(isbn13(2L * rnd.nextInt(BOOKS / 2))));
            queries.add(BookSearch.of(codes.get(rnd.nextInt(codes.size())).toLowerCase()));
            queries.add(new BookSearch("", BookSearch.Availability.NONE_AVAILABLE, true, BookSearch.Sort.NEWEST));
            queries.add(new BookSearch("author", BookSearch.Availability.ANY, false, BookSearch.Sort.AUTHOR));
        }
        for (int i = 0; i < 20; i++) { // warm-up, not measured
            app.catalog.searchBooks(queries.get(i), 0);
        }
        List<Long> micros = new ArrayList<>();
        for (int round = 0; round < 2; round++) {
            for (BookSearch q : queries) {
                int page = round == 0 ? 0 : 2;
                long s = System.nanoTime();
                var result = app.catalog.searchBooks(q, page);
                micros.add((System.nanoTime() - s) / 1_000);
                assertTrue(result.items().size() <= BookSearch.PAGE_SIZE);
            }
        }
        Collections.sort(micros);
        long p50 = micros.get(micros.size() / 2);
        long p95 = micros.get((int) Math.ceil(micros.size() * 0.95) - 1);
        long max = micros.get(micros.size() - 1);

        long b0 = System.nanoTime();
        Path backup = dir.resolve("perf-backup.sqlite");
        app.backups.backup(backup, false);
        long backupMs = (System.nanoTime() - b0) / 1_000_000;
        long r0 = System.nanoTime();
        var restored = app.backups.restore(backup, dir.resolve("perf-restored.sqlite"));
        long restoreMs = (System.nanoTime() - r0) / 1_000_000;
        assertTrue(restored.isValid());
        assertEquals(counts, restored.report().counts());

        Runtime rt = Runtime.getRuntime();
        String report = String.join("\n",
                "reference load: books=" + counts.get("books") + " copies=" + counts.get("copies") + " loans="
                        + counts.get("loans") + " members=" + counts.get("members") + " (generated in " + loadMs + " ms)",
                "database file bytes=" + Files.size(lib.dbFile),
                "search samples=" + micros.size() + " p50_ms=" + p50 / 1000.0 + " p95_ms=" + p95 / 1000.0 + " max_ms="
                        + max / 1000.0 + " limit_p95_ms=" + P95_LIMIT_MS,
                "backup_ms=" + backupMs + " restore_verified_ms=" + restoreMs + " total_ms=" + (backupMs + restoreMs)
                        + " limit_ms=" + RESTORE_LIMIT_MS,
                "jvm availableProcessors=" + rt.availableProcessors() + " maxHeapMiB=" + rt.maxMemory() / (1024 * 1024)
                        + " peakRss=" + peakRss(),
                "java=" + System.getProperty("java.version") + " os=" + System.getProperty("os.name") + " "
                        + System.getProperty("os.arch"), "");
        Files.writeString(Path.of("target/perf-results.txt"), report, StandardCharsets.UTF_8);
        System.out.println(report);
        assertTrue(p95 / 1000 <= P95_LIMIT_MS, "p95 " + p95 / 1000.0 + " ms");
        assertTrue(backupMs + restoreMs <= RESTORE_LIMIT_MS);
    }

    /** Peak resident set size of this JVM from /proc (Linux), or "n/a". */
    static String peakRss() {
        try {
            for (String line : Files.readAllLines(Path.of("/proc/self/status"))) {
                if (line.startsWith("VmHWM:")) {
                    return line.substring(6).strip();
                }
            }
        } catch (java.io.IOException | RuntimeException e) {
            // not Linux
        }
        return "n/a";
    }
}
