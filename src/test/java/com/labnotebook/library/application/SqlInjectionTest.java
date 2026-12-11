package com.labnotebook.library.application;

import com.labnotebook.library.domain.BookInput;
import com.labnotebook.library.domain.MemberInput;
import com.labnotebook.library.domain.ValidationException;
import com.labnotebook.library.support.TestLibrary;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;

/** NFR-04: hostile input is stored or searched as plain data and never alters SQL. */
class SqlInjectionTest {
    @TempDir
    Path dir;

    static final List<String> PAYLOADS = List.of(
            "' OR '1'='1", "x'); DROP TABLE books; --", "\" OR 1=1 --", "%' UNION SELECT name FROM sqlite_schema --",
            "1; DELETE FROM loans", "') OR 1=1; --");

    @Test
    void payloadsAreStoredLiterallyAndSearchFindsOnlyThem() {
        TestLibrary lib = TestLibrary.create(dir);
        lib.book("Innocent Title");
        for (String p : PAYLOADS) {
            lib.app.catalog.addBook(BookInput.of(p, p, null, "Injection", null, lib.app.config.clock().currentYear()));
            lib.app.memberService.registerMember(MemberInput.of(lib.app.memberService.generateMemberNo(lib.app.codes), p, p));
        }
        for (String p : PAYLOADS) {
            Page<BookSummary> page = lib.app.catalog.searchBooks(BookSearch.of(p), 0);
            assertEquals(1, page.totalItems(), "exact payload match only: " + p);
            assertEquals(p, page.items().get(0).title());
        }
        Map<String, Long> counts = lib.app.tm.read(tx -> new com.labnotebook.library.infrastructure.sqlite
                .SqliteReportRepository().tableCounts(tx));
        assertEquals(PAYLOADS.size() + 1L, counts.get("books"));
        assertEquals((long) PAYLOADS.size(), counts.get("members"));
    }

    @Test
    void identifiersCannotCarrySql() {
        TestLibrary lib = TestLibrary.create(dir);
        for (String p : PAYLOADS) {
            assertThrows(ValidationException.class, () -> lib.app.loanService.borrow(p, p));
            assertThrows(ValidationException.class, () -> lib.app.catalog.findCopy(p));
        }
    }

    @Test
    void sourceHasNoStringConcatenatedUserValuesInSql() throws Exception {
        // Static guard: SQL in repositories is built only from constants; dynamic parts are
        // whitelisted fragments (ORDER BY variants, optional AND clauses with '?').
        Path src = Path.of("src/main/java/com/labnotebook/library/infrastructure/sqlite");
        try (Stream<Path> files = Files.list(src)) {
            for (Path f : files.toList()) {
                String code = Files.readString(f);
                assertFalse(code.contains("createStatement().executeQuery(\"SELECT\" +"), f.toString());
                assertFalse(code.matches("(?s).*execute(Query|Update)?\\([^)]*\\+\\s*(input|text|query|name|code)\\b.*"),
                        f.toString());
            }
        }
    }
}
