package com.labnotebook.library.application;

import com.labnotebook.library.config.AppClock;
import com.labnotebook.library.domain.Book;
import com.labnotebook.library.domain.BookInput;
import com.labnotebook.library.domain.ConflictException;
import com.labnotebook.library.domain.Copy;
import com.labnotebook.library.domain.CopyStatus;
import com.labnotebook.library.domain.Identifiers;
import com.labnotebook.library.domain.NotFoundException;
import com.labnotebook.library.repository.AuditRepository;
import com.labnotebook.library.repository.BookRepository;
import com.labnotebook.library.repository.CopyRepository;
import com.labnotebook.library.repository.LoanRepository;
import com.labnotebook.library.repository.TransactionManager;
import com.labnotebook.library.repository.Tx;

import java.time.Instant;
import java.util.List;

/** Titles and copies (FR-02..FR-05, FR-11). */
public final class CatalogService {
    private final TransactionManager tm;
    private final BookRepository books;
    private final CopyRepository copies;
    private final LoanRepository loans;
    private final Audit audit;
    private final AppClock clock;

    public CatalogService(TransactionManager tm, BookRepository books, CopyRepository copies, LoanRepository loans,
                          AuditRepository audit, AppClock clock) {
        this.tm = tm;
        this.books = books;
        this.copies = copies;
        this.loans = loans;
        this.audit = new Audit(audit);
        this.clock = clock;
    }

    public AppClock clock() {
        return clock;
    }

    public Book addBook(BookInput input) {
        return tm.write(tx -> addBook(tx, input, clock.now()));
    }

    Book addBook(Tx tx, BookInput input, Instant now) {
        if (input.isbn() != null) {
            books.findByIsbn(tx, input.isbn()).ifPresent(existing -> {
                throw new ConflictException("ISBN already registered for title " + existing.id());
            });
        }
        Book book = books.insert(tx, input, now);
        audit.record(tx, AuditAction.BOOK_ADDED, "BOOK", book.id(), now,
                "isbn=" + (book.isbn() == null ? "none" : book.isbn()));
        return book;
    }

    public Book editBook(long bookId, BookInput input) {
        return tm.write(tx -> {
            Instant now = clock.now();
            Book current = requireBook(tx, bookId);
            if (current.isArchived()) {
                throw new ConflictException("archived titles cannot be edited");
            }
            if (input.isbn() != null) {
                books.findByIsbn(tx, input.isbn()).filter(other -> other.id() != bookId).ifPresent(other -> {
                    throw new ConflictException("ISBN already registered for title " + other.id());
                });
            }
            Book updated = books.update(tx, bookId, input, now);
            audit.record(tx, AuditAction.BOOK_UPDATED, "BOOK", bookId, now, "fields=title,author,isbn,category,year");
            return updated;
        });
    }

    public Book archiveBook(long bookId) {
        return tm.write(tx -> {
            Instant now = clock.now();
            Book current = requireBook(tx, bookId);
            if (current.isArchived()) {
                throw new ConflictException("title is already archived");
            }
            int active = loans.countActiveByBook(tx, bookId);
            if (active > 0) {
                throw new ConflictException("title has " + active + " active loan(s); return them before archiving");
            }
            Book archived = books.archive(tx, bookId, now);
            audit.record(tx, AuditAction.BOOK_ARCHIVED, "BOOK", bookId, now, null);
            return archived;
        });
    }

    public Book findBook(long bookId) {
        return tm.read(tx -> requireBook(tx, bookId));
    }

    public Copy addCopy(long bookId, String inventoryCode) {
        String code = Identifiers.normalize(inventoryCode, "inventory code");
        return tm.write(tx -> addCopy(tx, bookId, code, clock.now()));
    }

    Copy addCopy(Tx tx, long bookId, String code, Instant now) {
        Book book = requireBook(tx, bookId);
        if (book.isArchived()) {
            throw new ConflictException("cannot add copies to an archived title");
        }
        if (copies.findByCode(tx, code).isPresent()) {
            throw new ConflictException("inventory code " + code + " is already in use");
        }
        Copy copy = copies.insert(tx, bookId, code, now);
        audit.record(tx, AuditAction.COPY_ADDED, "COPY", copy.id(), now, "book=" + bookId + " code=" + code);
        return copy;
    }

    /** Returns a new unused inventory code. */
    public String generateInventoryCode(CodeGenerator generator) {
        return tm.read(tx -> {
            for (int attempt = 0; attempt < 10; attempt++) {
                String candidate = Identifiers.normalize(generator.next(), "inventory code");
                if (copies.findByCode(tx, candidate).isEmpty()) {
                    return candidate;
                }
            }
            throw new ConflictException("could not generate a unique inventory code");
        });
    }

    public List<Copy> listCopies(long bookId) {
        return tm.read(tx -> {
            requireBook(tx, bookId);
            return copies.listByBook(tx, bookId);
        });
    }

    public Copy findCopy(String inventoryCode) {
        String code = Identifiers.normalize(inventoryCode, "inventory code");
        return tm.read(tx -> copies.findByCode(tx, code)
                .orElseThrow(() -> new NotFoundException("copy " + code + " not found")));
    }

    public Copy withdrawCopy(String inventoryCode) {
        String code = Identifiers.normalize(inventoryCode, "inventory code");
        return tm.write(tx -> {
            Instant now = clock.now();
            Copy copy = copies.findByCode(tx, code).orElseThrow(() -> new NotFoundException("copy " + code + " not found"));
            if (copy.status() == CopyStatus.WITHDRAWN) {
                throw new ConflictException("copy is already withdrawn");
            }
            if (copy.status() == CopyStatus.LOANED) {
                throw new ConflictException("copy is on loan; it must be returned before it can be withdrawn");
            }
            if (!copies.changeStatus(tx, copy.id(), CopyStatus.AVAILABLE, CopyStatus.WITHDRAWN, now)) {
                throw new ConflictException("copy status changed concurrently; try again");
            }
            audit.record(tx, AuditAction.COPY_WITHDRAWN, "COPY", copy.id(), now, "code=" + code);
            return copies.findById(tx, copy.id()).orElseThrow();
        });
    }

    public Page<BookSummary> searchBooks(BookSearch search, int pageIndex) {
        return tm.read(tx -> books.search(tx, search, pageIndex, BookSearch.PAGE_SIZE));
    }

    private Book requireBook(Tx tx, long bookId) {
        return books.findById(tx, bookId).orElseThrow(() -> new NotFoundException("title " + bookId + " not found"));
    }
}
