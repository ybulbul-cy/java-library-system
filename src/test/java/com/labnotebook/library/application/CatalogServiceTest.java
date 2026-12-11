package com.labnotebook.library.application;

import com.labnotebook.library.domain.Book;
import com.labnotebook.library.domain.BookInput;
import com.labnotebook.library.domain.ConflictException;
import com.labnotebook.library.domain.Copy;
import com.labnotebook.library.domain.CopyStatus;
import com.labnotebook.library.domain.Member;
import com.labnotebook.library.domain.NotFoundException;
import com.labnotebook.library.domain.ValidationException;
import com.labnotebook.library.repository.AuditRepository.AuditEntry;
import com.labnotebook.library.support.TestLibrary;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** FR-02, FR-03, FR-04, FR-05, FR-11; TC-02, TC-03, TC-11. */
class CatalogServiceTest {
    @TempDir
    Path dir;
    TestLibrary lib;
    CatalogService catalog;

    @BeforeEach
    void setUp() {
        lib = TestLibrary.create(dir);
        catalog = lib.app.catalog;
    }

    private BookInput input(String title, String author, String isbn) {
        return BookInput.of(title, author, isbn, "Testing", "2021", lib.app.config.clock().currentYear());
    }

    @Test
    void tc02IsbnValidDuplicateAndInvalid() {
        Book first = catalog.addBook(input("Ledger of Small Things", "R. Quill", "978-0-306-40615-7"));
        assertEquals("9780306406157", first.isbn());
        // same edition given as ISBN-10 is still a duplicate
        assertThrows(ConflictException.class, () -> catalog.addBook(input("Dup", "X", "0306406152")));
        assertThrows(ValidationException.class, () -> catalog.addBook(input("Bad", "X", "978-0-306-40615-8")));
        Book noIsbn1 = catalog.addBook(input("No Isbn A", "X", null));
        Book noIsbn2 = catalog.addBook(input("No Isbn B", "X", ""));
        assertNotEquals(noIsbn1.id(), noIsbn2.id(), "multiple titles without ISBN are allowed");
    }

    @Test
    void editBookValidatesAndKeepsIsbnUnique() {
        Book a = catalog.addBook(input("Alpha Volume", "A", "9780306406157"));
        Book b = catalog.addBook(input("Beta Volume", "B", null));
        Book edited = catalog.editBook(b.id(), input("Beta Volume 2nd ed.", "B. Second", null));
        assertEquals("Beta Volume 2nd ed.", edited.title());
        assertThrows(ConflictException.class, () -> catalog.editBook(b.id(), input("Beta", "B", "9780306406157")));
        // re-saving its own ISBN is fine
        catalog.editBook(a.id(), input("Alpha Volume", "A", "0306406152"));
        assertThrows(NotFoundException.class, () -> catalog.editBook(424242, input("x", "y", null)));
        assertEquals(List.of("BOOK_ADDED", "BOOK_UPDATED"),
                lib.app.tm.read(tx -> lib.app.audit.listForEntity(tx, "BOOK", b.id())).stream()
                        .map(AuditEntry::action).toList());
    }

    @Test
    void tc03TwoCopiesHaveDistinctCodesAndIndependentStatus() {
        Book book = lib.book("Twin Copies");
        Copy c1 = lib.copy(book);
        Copy c2 = catalog.addCopy(book.id(), "  zq9-manual-77 ");
        assertEquals("ZQ9-MANUAL-77", c2.inventoryCode());
        assertNotEquals(c1.inventoryCode(), c2.inventoryCode());
        Member m = lib.member("Reader");
        lib.app.loanService.borrow(m.memberNo(), c1.inventoryCode());
        assertEquals(CopyStatus.LOANED, catalog.findCopy(c1.inventoryCode()).status());
        assertEquals(CopyStatus.AVAILABLE, catalog.findCopy(c2.inventoryCode()).status());
        assertEquals(2, catalog.listCopies(book.id()).size());
        assertThrows(ConflictException.class, () -> catalog.addCopy(book.id(), c1.inventoryCode().toLowerCase()));
        assertThrows(NotFoundException.class, () -> catalog.addCopy(987654, "VALID-CODE-1"));
        assertThrows(ValidationException.class, () -> catalog.addCopy(book.id(), "bad code"));
    }

    @Test
    void tc11WithdrawLoanedCopyIsRejectedAndHistoryKept() {
        Book book = lib.book("Withdraw Me");
        Copy copy = lib.copy(book);
        Member m = lib.member("Holder");
        lib.app.loanService.borrow(m.memberNo(), copy.inventoryCode());
        assertThrows(ConflictException.class, () -> catalog.withdrawCopy(copy.inventoryCode()));
        assertEquals(CopyStatus.LOANED, catalog.findCopy(copy.inventoryCode()).status());
        lib.app.loanService.returnLoan(copy.inventoryCode());
        Copy withdrawn = catalog.withdrawCopy(copy.inventoryCode());
        assertEquals(CopyStatus.WITHDRAWN, withdrawn.status());
        assertTrue(withdrawn.withdrawnAt() != null);
        assertThrows(ConflictException.class, () -> catalog.withdrawCopy(copy.inventoryCode()));
        assertEquals(1, lib.app.reports.copyHistory(copy.inventoryCode()).size(), "loan history preserved");
        // a withdrawn copy cannot be borrowed
        assertThrows(ConflictException.class, () -> lib.app.loanService.borrow(m.memberNo(), copy.inventoryCode()));
        List<String> actions = lib.app.tm.read(tx -> lib.app.audit.listForEntity(tx, "COPY", copy.id())).stream()
                .map(AuditEntry::action).toList();
        assertEquals(List.of("COPY_ADDED", "COPY_WITHDRAWN"), actions);
    }

    @Test
    void fr05ArchiveBlockedByActiveLoanThenPreservesHistory() {
        Book book = lib.book("Archive Candidate");
        Copy copy = lib.copy(book);
        Member m = lib.member("Borrower");
        lib.app.loanService.borrow(m.memberNo(), copy.inventoryCode());
        assertThrows(ConflictException.class, () -> catalog.archiveBook(book.id()));
        lib.app.loanService.returnLoan(copy.inventoryCode());
        Book archived = catalog.archiveBook(book.id());
        assertTrue(archived.isArchived());
        assertThrows(ConflictException.class, () -> catalog.archiveBook(book.id()));
        assertThrows(ConflictException.class, () -> catalog.addCopy(book.id(), "NEW-COPY-AFTER"));
        assertThrows(ConflictException.class, () -> catalog.editBook(book.id(), input("x", "y", null)));
        assertThrows(ConflictException.class, () -> lib.app.loanService.borrow(m.memberNo(), copy.inventoryCode()));
        assertEquals(1, lib.app.reports.memberHistory(m.memberNo()).loans().size());
        // hidden from default search, visible when archived titles are included
        assertEquals(0, catalog.searchBooks(BookSearch.of("Archive Candidate"), 0).totalItems());
        assertEquals(1, catalog.searchBooks(new BookSearch("Archive Candidate", BookSearch.Availability.ANY, true,
                BookSearch.Sort.TITLE), 0).totalItems());
        assertThrows(NotFoundException.class, () -> catalog.archiveBook(55555));
    }

    @Test
    void fr04SearchUnicodeIsbnCodeAndAvailability() {
        Book arabic = catalog.addBook(input("حديقة الأرقام", "سمر الوادي", null));
        Book accented = catalog.addBook(input("Élan Vital Notes", "Zoë Example", "9780306406157"));
        Book plain = lib.book("Plain Ordinary Title");
        Copy ac = lib.copy(arabic);
        lib.copy(plain);
        assertEquals(List.of(arabic.id()), ids(catalog.searchBooks(BookSearch.of("الأرقام"), 0)));
        assertEquals(List.of(arabic.id()), ids(catalog.searchBooks(BookSearch.of("سمر"), 0)), "author search");
        assertEquals(List.of(accented.id()), ids(catalog.searchBooks(BookSearch.of("élan"), 0)), "case-insensitive");
        assertEquals(List.of(accented.id()), ids(catalog.searchBooks(BookSearch.of("ZOË"), 0)));
        assertEquals(List.of(accented.id()), ids(catalog.searchBooks(BookSearch.of("978-0-306-40615-7"), 0)));
        assertEquals(List.of(accented.id()), ids(catalog.searchBooks(BookSearch.of("0306406152"), 0)), "ISBN-10 query");
        assertEquals(List.of(arabic.id()), ids(catalog.searchBooks(BookSearch.of(ac.inventoryCode().toLowerCase()), 0)));
        // availability filters
        assertEquals(List.of(arabic.id(), plain.id()).stream().sorted().toList(),
                ids(catalog.searchBooks(new BookSearch("", BookSearch.Availability.AVAILABLE_NOW, false,
                        BookSearch.Sort.NEWEST), 0)).stream().sorted().toList());
        assertEquals(List.of(accented.id()), ids(catalog.searchBooks(new BookSearch(null,
                BookSearch.Availability.NONE_AVAILABLE, false, BookSearch.Sort.TITLE), 0)));
        Member m = lib.member("Searcher");
        lib.app.loanService.borrow(m.memberNo(), ac.inventoryCode());
        BookSummary s = catalog.searchBooks(BookSearch.of("حديقة"), 0).items().get(0);
        assertEquals(0, s.availableCopies());
        assertEquals(1, s.loanedCopies());
    }

    @Test
    void fr04WildcardsInQueryAreLiteral() {
        lib.book("100% Literal_Title");
        lib.book("1000 Other Title");
        assertEquals(1, catalog.searchBooks(BookSearch.of("100%"), 0).totalItems());
        // "other title" would match r_t if '_' were a wildcard; no title contains the literal text
        assertEquals(0, catalog.searchBooks(BookSearch.of("r_t"), 0).totalItems(),
                "underscore must not act as a single-character wildcard");
        assertEquals(1, catalog.searchBooks(BookSearch.of("Literal_T"), 0).totalItems());
    }

    @Test
    void fr04PaginationIsStableAndComplete() {
        for (int i = 0; i < 45; i++) {
            catalog.addBook(input(String.format("Paged Title %02d", 44 - i), "Same Author", null));
        }
        List<Long> seen = new ArrayList<>();
        Page<BookSummary> page = catalog.searchBooks(BookSearch.of("paged"), 0);
        assertEquals(45, page.totalItems());
        assertEquals(3, page.totalPages());
        assertFalse(page.hasPrevious());
        int index = 0;
        while (true) {
            assertTrue(page.items().size() <= BookSearch.PAGE_SIZE);
            page.items().forEach(b -> seen.add(b.id()));
            if (!page.hasNext()) {
                break;
            }
            page = catalog.searchBooks(BookSearch.of("paged"), ++index);
            assertTrue(page.hasPrevious());
        }
        assertEquals(45, seen.size());
        assertEquals(45, seen.stream().distinct().count(), "no row on two pages");
        // fixed sort: titles ascending
        List<String> titles = catalog.searchBooks(BookSearch.of("paged"), 0).items().stream().map(BookSummary::title).toList();
        assertEquals(titles.stream().sorted(String.CASE_INSENSITIVE_ORDER).toList(), titles);
        // same query twice gives the same order
        assertEquals(ids(catalog.searchBooks(BookSearch.of("paged"), 1)), ids(catalog.searchBooks(BookSearch.of("paged"), 1)));
        // sort allow-list variants all work
        for (BookSearch.Sort sort : BookSearch.Sort.values()) {
            assertEquals(20, catalog.searchBooks(new BookSearch("paged", null, false, sort), 0).items().size());
        }
        // out-of-range pages are empty, negative pages are clamped
        assertEquals(0, catalog.searchBooks(BookSearch.of("paged"), 9).items().size());
        assertEquals(0, catalog.searchBooks(BookSearch.of("paged"), -3).pageIndex());
    }

    private static List<Long> ids(Page<BookSummary> page) {
        return page.items().stream().map(BookSummary::id).toList();
    }
}
