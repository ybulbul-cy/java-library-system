package com.labnotebook.library.support;

import com.labnotebook.library.cli.AppContext;
import com.labnotebook.library.config.AppClock;
import com.labnotebook.library.config.AppConfig;
import com.labnotebook.library.domain.Book;
import com.labnotebook.library.domain.BookInput;
import com.labnotebook.library.domain.Copy;
import com.labnotebook.library.domain.Member;
import com.labnotebook.library.domain.MemberInput;
import com.labnotebook.library.repository.LoanRepository;

import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;

/** Builds an application on a temporary database with a controllable clock. All data is synthetic. */
public final class TestLibrary {
    public static final ZoneId ZONE = ZoneId.of("Asia/Jerusalem");
    /** 2026-03-10 09:00 local time. */
    public static final Instant START = Instant.parse("2026-03-10T07:00:00Z");

    public final MutableClock clock;
    public final AppContext app;
    public final Path dbFile;
    public final Path dir;

    private TestLibrary(Path dir, LoanRepository loans) {
        this.dir = dir;
        this.dbFile = dir.resolve("vault-" + Long.toHexString(System.nanoTime()) + ".sqlite");
        this.clock = new MutableClock(START, ZONE);
        AppConfig config = new AppConfig(dbFile, ZONE, dir.resolve("exports"), new AppClock(clock));
        this.app = loans == null ? AppContext.open(config) : AppContext.openWithLoanRepository(config, loans);
    }

    public static TestLibrary create(Path dir) {
        return new TestLibrary(dir, null);
    }

    public static TestLibrary createWithLoans(Path dir, LoanRepository loans) {
        return new TestLibrary(dir, loans);
    }

    public LocalDate today() {
        return LocalDate.ofInstant(clock.instant(), ZONE);
    }

    public void advanceDays(long days) {
        clock.advance(Duration.ofDays(days));
    }

    public Book book(String title) {
        return app.catalog.addBook(BookInput.of(title, "Synthetic Author", null, "Testing", "2020",
                app.config.clock().currentYear()));
    }

    private int seq = 0;

    public Copy copy(Book book) {
        return app.catalog.addCopy(book.id(), app.catalog.generateInventoryCode(app.codes));
    }

    public Member member(String name) {
        seq++;
        return app.memberService.registerMember(MemberInput.of(app.memberService.generateMemberNo(app.codes), name, null));
    }

    public Connection rawConnection() throws SQLException {
        Connection c = DriverManager.getConnection("jdbc:sqlite:" + dbFile);
        c.createStatement().execute("PRAGMA foreign_keys = ON");
        return c;
    }

    public int seq() {
        return seq;
    }
}
