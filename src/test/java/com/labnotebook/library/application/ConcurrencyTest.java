package com.labnotebook.library.application;

import com.labnotebook.library.cli.AppContext;
import com.labnotebook.library.config.AppClock;
import com.labnotebook.library.config.AppConfig;
import com.labnotebook.library.domain.ConflictException;
import com.labnotebook.library.domain.Copy;
import com.labnotebook.library.domain.Member;
import com.labnotebook.library.support.TestLibrary;
import org.junit.jupiter.api.RepeatedTest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** TC-07 and NFR-02: concurrent writers cannot double-lend a copy or exceed the loan limit. */
class ConcurrencyTest {
    @TempDir
    Path dir;

    /** Outcome of one attempt: "OK", "CONFLICT" or the unexpected exception class. */
    private static List<String> race(int threads, java.util.function.IntFunction<Callable<?>> attempt) throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        CountDownLatch ready = new CountDownLatch(threads);
        CountDownLatch go = new CountDownLatch(1);
        List<Future<String>> futures = new ArrayList<>();
        for (int i = 0; i < threads; i++) {
            int n = i;
            futures.add(pool.submit(() -> {
                ready.countDown();
                go.await();
                try {
                    attempt.apply(n).call();
                    return "OK";
                } catch (ConflictException e) {
                    return "CONFLICT";
                } catch (Exception e) {
                    return e.getClass().getSimpleName() + ": " + e.getMessage();
                }
            }));
        }
        assertTrue(ready.await(10, TimeUnit.SECONDS));
        go.countDown();
        List<String> out = new ArrayList<>();
        for (Future<String> f : futures) {
            out.add(f.get(30, TimeUnit.SECONDS));
        }
        pool.shutdown();
        return out;
    }

    @RepeatedTest(5)
    void tc07TwoSimultaneousBorrowsOfOneCopyExactlyOneSucceeds() throws Exception {
        TestLibrary lib = TestLibrary.create(dir.resolve("r" + System.nanoTime()));
        Copy c = lib.copy(lib.book("Single Copy"));
        Member a = lib.member("Racer A");
        Member b = lib.member("Racer B");
        String[] who = {a.memberNo(), b.memberNo()};
        List<String> results = race(2, i -> () -> lib.app.loanService.borrow(who[i], c.inventoryCode()));
        assertEquals(1, results.stream().filter("OK"::equals).count(), results.toString());
        assertEquals(1, results.stream().filter("CONFLICT"::equals).count(), results.toString());
        assertEquals(1, lib.app.reports.activeLoans(LoanFilter.all()).size());
        assertTrue(lib.app.reports.consistencyProblems().isEmpty());
    }

    @Test
    void tc07EightThreadsOnTwoIndependentConnectionsStillOneLoan() throws Exception {
        TestLibrary lib = TestLibrary.create(dir);
        Copy c = lib.copy(lib.book("Hot Copy"));
        List<String> members = new ArrayList<>();
        for (int i = 0; i < 8; i++) {
            members.add(lib.member("Crowd " + i).memberNo());
        }
        // A second, fully separate application instance on the same file stands in for a second process.
        AppContext other = AppContext.open(new AppConfig(lib.dbFile, TestLibrary.ZONE, dir.resolve("x"),
                new AppClock(lib.clock)));
        List<String> results = race(8, i -> () -> (i % 2 == 0 ? lib.app : other).loanService
                .borrow(members.get(i), c.inventoryCode()));
        assertEquals(1, results.stream().filter("OK"::equals).count(), results.toString());
        assertEquals(7, results.stream().filter("CONFLICT"::equals).count(), results.toString());
        assertEquals(1, lib.app.reports.activeLoans(LoanFilter.all()).size());
    }

    @Test
    void concurrentBorrowsBySameMemberNeverExceedThree() throws Exception {
        TestLibrary lib = TestLibrary.create(dir);
        Member m = lib.member("Greedy");
        List<String> codes = new ArrayList<>();
        for (int i = 0; i < 6; i++) {
            codes.add(lib.copy(lib.book("Pile " + i)).inventoryCode());
        }
        List<String> results = race(6, i -> () -> lib.app.loanService.borrow(m.memberNo(), codes.get(i)));
        assertEquals(3, results.stream().filter("OK"::equals).count(), results.toString());
        assertEquals(3, results.stream().filter("CONFLICT"::equals).count(), results.toString());
        assertEquals(3, lib.app.reports.activeLoans(new LoanFilter(m.memberNo(), false)).size());
    }

    @Test
    void concurrentReturnsCloseTheLoanOnce() throws Exception {
        TestLibrary lib = TestLibrary.create(dir);
        Copy c = lib.copy(lib.book("Double Return"));
        Member m = lib.member("Returner");
        lib.app.loanService.borrow(m.memberNo(), c.inventoryCode());
        List<String> results = race(4, i -> () -> lib.app.loanService.returnLoan(c.inventoryCode()));
        assertEquals(1, results.stream().filter("OK"::equals).count(), results.toString());
        assertEquals(3, results.stream().filter("CONFLICT"::equals).count(), results.toString());
        assertTrue(lib.app.reports.consistencyProblems().isEmpty());
    }
}
