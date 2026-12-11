package com.labnotebook.library.cli;

import com.labnotebook.library.application.BookSearch;
import com.labnotebook.library.application.BookSummary;
import com.labnotebook.library.application.InventoryRow;
import com.labnotebook.library.application.InventorySummary;
import com.labnotebook.library.application.IntegrityReport;
import com.labnotebook.library.application.LoanFilter;
import com.labnotebook.library.application.LoanSummary;
import com.labnotebook.library.application.MemberHistory;
import com.labnotebook.library.application.Page;
import com.labnotebook.library.application.ReportTable;
import com.labnotebook.library.domain.Book;
import com.labnotebook.library.domain.BookInput;
import com.labnotebook.library.domain.ConflictException;
import com.labnotebook.library.domain.Copy;
import com.labnotebook.library.domain.Identifiers;
import com.labnotebook.library.domain.LibraryException;
import com.labnotebook.library.domain.Loan;
import com.labnotebook.library.domain.Member;
import com.labnotebook.library.domain.MemberInput;
import com.labnotebook.library.domain.ValidationException;

import java.io.PrintStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.TreeMap;
import java.util.function.Function;

/** Interactive, line-based menu (SRS section 4). */
final class Menu {
    private final AppContext app;
    private final Terminal t;
    private final boolean verbose;
    private final PrintStream err;

    Menu(AppContext app, Terminal terminal, boolean verbose, PrintStream err) {
        this.app = app;
        this.t = terminal;
        this.verbose = verbose;
        this.err = err;
    }

    int run() {
        t.println("LAB NOTEBOOK Library " + Main.VERSION + " | database " + app.database.file().getFileName()
                + " | today " + app.config.clock().today() + " (" + app.config.zone().getId() + ")");
        t.println("Type 'cancel' at any prompt to abandon the current step without changes.");
        while (true) {
            t.println();
            t.println("1 Books  2 Copies  3 Members  4 Borrow  5 Return  6 Renew  7 Reports  8 Backup/verify  0 Exit");
            String choice;
            try {
                choice = t.ask("Choose");
            } catch (Terminal.Cancelled c) {
                continue;
            } catch (Terminal.EndOfInput e) {
                t.println("Input closed; exiting.");
                return Main.OK;
            }
            if (choice.equals("0")) {
                t.println("Goodbye.");
                return Main.OK;
            }
            Runnable action = switch (choice) {
                case "1" -> this::books;
                case "2" -> this::copies;
                case "3" -> this::members;
                case "4" -> this::borrow;
                case "5" -> this::returnCopy;
                case "6" -> this::renew;
                case "7" -> this::reports;
                case "8" -> this::backup;
                default -> null;
            };
            if (action == null) {
                t.println("Unknown choice. Enter a number from the menu.");
                continue;
            }
            try {
                guarded(action);
            } catch (Terminal.EndOfInput e) {
                t.println("Input closed; the unfinished step was not saved. Exiting.");
                return Main.OK;
            }
        }
    }

    /** Runs one step; failures are reported and nothing partial is saved. */
    private void guarded(Runnable action) {
        try {
            action.run();
        } catch (Terminal.Cancelled c) {
            t.println("Cancelled. Nothing was changed.");
        } catch (LibraryException e) {
            t.println("Error: " + e.getMessage());
            Main.details(verboseArgs(), e, err);
        } catch (Terminal.EndOfInput e) {
            throw e;
        } catch (RuntimeException e) {
            t.println("Error: unexpected internal error; the step was not saved."
                    + (verbose ? "" : " Start with --verbose for details."));
            Main.details(verboseArgs(), e, err);
        }
    }

    private CliArgs verboseArgs() {
        return new CliArgs(null, null, null, CliArgs.Action.MENU, null, null, false, null, verbose);
    }

    /** Sub-menu loop: shows the options, runs the chosen one, returns on 0. */
    private void submenu(String title, String options, Function<String, Runnable> pick) {
        while (true) {
            t.println();
            t.println(title + ": " + options + "  0 Back");
            String c = t.ask("Choose");
            if (c.equals("0")) {
                return;
            }
            Runnable r = pick.apply(c);
            if (r == null) {
                t.println("Unknown choice.");
            } else {
                guarded(r);
            }
        }
    }

    // ---- books --------------------------------------------------------------------------------

    private void books() {
        submenu("Books", "1 Add  2 Edit  3 Search  4 Archive  5 Show", c -> switch (c) {
            case "1" -> this::addBook;
            case "2" -> this::editBook;
            case "3" -> this::searchBooks;
            case "4" -> this::archiveBook;
            case "5" -> this::showBook;
            default -> null;
        });
    }

    private void addBook() {
        BookInput input = readBook(null);
        if (!t.confirm("Save this title")) {
            t.println("Not saved.");
            return;
        }
        Book b = app.catalog.addBook(input);
        t.println("Saved title ID " + b.id() + ": " + b.title());
    }

    private BookInput readBook(Book current) {
        while (true) {
            String title = t.askOr("Title", current == null ? null : current.title());
            String author = t.askOr("Author", current == null ? null : current.author());
            String isbn = t.askOr("ISBN (optional, 'none' to clear)", current == null ? null : current.isbn());
            String category = t.askOr("Category", current == null ? null : current.category());
            String year = t.askOr("Year (optional, 'none' to clear)",
                    current == null || current.year() == null ? null : current.year().toString());
            try {
                BookInput in = BookInput.of(title, author, clear(isbn), category, clear(year),
                        app.config.clock().currentYear());
                t.println("Title: " + in.title() + " | Author: " + in.author() + " | ISBN: "
                        + (in.isbn() == null ? "-" : in.isbn()) + " | Category: " + in.category() + " | Year: "
                        + (in.year() == null ? "-" : in.year()));
                return in;
            } catch (ValidationException e) {
                t.println("Invalid: " + e.getMessage() + ". Please enter the details again (or cancel).");
            }
        }
    }

    private static String clear(String v) {
        return v != null && v.equalsIgnoreCase("none") ? null : v;
    }

    private void editBook() {
        Book b = app.catalog.findBook(t.askId("Title ID"));
        printBook(b);
        BookInput input = readBook(b);
        if (!t.confirm("Save changes")) {
            t.println("Not saved.");
            return;
        }
        Book saved = app.catalog.editBook(b.id(), input);
        t.println("Updated title ID " + saved.id() + ".");
    }

    private void archiveBook() {
        Book b = app.catalog.findBook(t.askId("Title ID"));
        printBook(b);
        if (!t.confirm("Archive this title (it stays in history but cannot be lent)")) {
            t.println("Not archived.");
            return;
        }
        app.catalog.archiveBook(b.id());
        t.println("Archived title ID " + b.id() + ".");
    }

    private void showBook() {
        Book b = app.catalog.findBook(t.askId("Title ID"));
        printBook(b);
        List<Copy> copies = app.catalog.listCopies(b.id());
        printCopies(copies);
    }

    private void printBook(Book b) {
        t.println("ID " + b.id() + " | " + b.title() + " | " + b.author() + " | ISBN " + (b.isbn() == null ? "-" : b.isbn())
                + " | " + b.category() + " | " + (b.year() == null ? "-" : b.year())
                + (b.isArchived() ? " | ARCHIVED" : ""));
    }

    private void printCopies(List<Copy> copies) {
        if (copies.isEmpty()) {
            t.println("No copies.");
            return;
        }
        List<List<String>> rows = new ArrayList<>();
        for (Copy c : copies) {
            rows.add(List.of(c.inventoryCode(), c.status().name()));
        }
        table(List.of("Inventory code", "Status"), rows);
    }

    private void searchBooks() {
        String text = t.ask("Search text (title, author, ISBN or inventory code; empty = all)");
        String avail = t.choose("Availability", "any", "any", "available", "none");
        String sort = t.choose("Sort", "title", "title", "author", "year", "newest");
        boolean archived = t.choose("Include archived", "no", "no", "yes").equals("yes");
        BookSearch search = new BookSearch(text, switch (avail) {
            case "available" -> BookSearch.Availability.AVAILABLE_NOW;
            case "none" -> BookSearch.Availability.NONE_AVAILABLE;
            default -> BookSearch.Availability.ANY;
        }, archived, BookSearch.Sort.valueOf(sort.toUpperCase(Locale.ROOT)));
        int page = 0;
        while (true) {
            Page<BookSummary> p = app.catalog.searchBooks(search, page);
            List<List<String>> rows = new ArrayList<>();
            for (BookSummary b : p.items()) {
                rows.add(List.of(Long.toString(b.id()), b.title(), b.author(), b.year() == null ? "-" : b.year().toString(),
                        b.isbn() == null ? "-" : b.isbn(), b.availableCopies() + "/" + (b.availableCopies()
                                + b.loanedCopies()) + (b.archived() ? " archived" : "")));
            }
            if (rows.isEmpty()) {
                t.println("No titles found.");
                return;
            }
            table(List.of("ID", "Title", "Author", "Year", "ISBN", "Available"), rows);
            t.println("Page " + (p.pageIndex() + 1) + " of " + p.totalPages() + " (" + p.totalItems() + " titles)");
            if (!p.hasNext() && !p.hasPrevious()) {
                return;
            }
            String nav = t.ask((p.hasNext() ? "n = next, " : "") + (p.hasPrevious() ? "p = previous, " : "")
                    + "Enter = done").toLowerCase(Locale.ROOT);
            if (nav.equals("n") && p.hasNext()) {
                page++;
            } else if (nav.equals("p") && p.hasPrevious()) {
                page--;
            } else {
                return;
            }
        }
    }

    // ---- copies -------------------------------------------------------------------------------

    private void copies() {
        submenu("Copies", "1 Add  2 List  3 Withdraw", c -> switch (c) {
            case "1" -> this::addCopy;
            case "2" -> () -> printCopies(app.catalog.listCopies(app.catalog.findBook(t.askId("Title ID")).id()));
            case "3" -> this::withdrawCopy;
            default -> null;
        });
    }

    private void addCopy() {
        Book b = app.catalog.findBook(t.askId("Title ID"));
        printBook(b);
        String suggested = app.catalog.generateInventoryCode(app.codes);
        String code = chooseIdentifier("Inventory code", suggested);
        if (!t.confirm("Add copy " + code + " to title ID " + b.id())) {
            t.println("Not added.");
            return;
        }
        Copy c = app.catalog.addCopy(b.id(), code);
        t.println("Added copy " + c.inventoryCode() + " (status " + c.status() + ").");
    }

    /** Offers a random code; a manual one is accepted but weak ones need confirmation. */
    private String chooseIdentifier(String label, String suggested) {
        while (true) {
            String raw = t.ask(label + " (Enter = use generated " + suggested + ")");
            if (raw.isEmpty()) {
                return suggested;
            }
            String code;
            try {
                code = Identifiers.normalize(raw, label.toLowerCase(Locale.ROOT));
            } catch (ValidationException e) {
                t.println("Invalid: " + e.getMessage());
                continue;
            }
            if (Identifiers.isGuessable(code)) {
                t.println("Warning: " + code + " is short or predictable and easy to guess.");
                if (!t.confirm("Use it anyway")) {
                    continue;
                }
            }
            return code;
        }
    }

    private void withdrawCopy() {
        Copy c = app.catalog.findCopy(t.ask("Inventory code"));
        t.println("Copy " + c.inventoryCode() + " of title ID " + c.bookId() + " is " + c.status() + ".");
        if (!t.confirm("Withdraw this copy permanently")) {
            t.println("Not withdrawn.");
            return;
        }
        app.catalog.withdrawCopy(c.inventoryCode());
        t.println("Withdrawn " + c.inventoryCode() + ".");
    }

    // ---- members ------------------------------------------------------------------------------

    private void members() {
        submenu("Members", "1 Register  2 Edit  3 Deactivate  4 List  5 Show", c -> switch (c) {
            case "1" -> this::registerMember;
            case "2" -> this::editMember;
            case "3" -> this::deactivateMember;
            case "4" -> this::listMembers;
            case "5" -> () -> printHistory(app.reports.memberHistory(t.ask("Member number")));
            default -> null;
        });
    }

    private void registerMember() {
        String no = chooseIdentifier("Member number", app.memberService.generateMemberNo(app.codes));
        MemberInput input;
        while (true) {
            String name = t.ask("Name");
            String contact = t.ask("Contact (optional)");
            try {
                input = MemberInput.of(no, name, contact);
                break;
            } catch (ValidationException e) {
                t.println("Invalid: " + e.getMessage());
            }
        }
        if (!t.confirm("Register " + input.name() + " as " + input.memberNo())) {
            t.println("Not registered.");
            return;
        }
        Member m = app.memberService.registerMember(input);
        t.println("Registered member " + m.memberNo() + ".");
    }

    private void editMember() {
        Member m = app.memberService.findMember(t.ask("Member number"));
        t.println(m.memberNo() + " | " + m.name() + " | " + m.status() + " (the member number cannot change)");
        String name = t.askOr("Name", m.name());
        String contact = t.askOr("Contact ('none' to clear)", m.contact());
        if (!t.confirm("Save changes")) {
            t.println("Not saved.");
            return;
        }
        app.memberService.editMember(m.memberNo(), name, clear(contact) == null ? "" : contact);
        t.println("Updated member " + m.memberNo() + ".");
    }

    private void deactivateMember() {
        Member m = app.memberService.findMember(t.ask("Member number"));
        t.println(m.memberNo() + " | " + m.name() + " | " + m.status());
        if (!t.confirm("Deactivate (no new loans or renewals; returns still allowed)")) {
            t.println("Not changed.");
            return;
        }
        app.memberService.deactivateMember(m.memberNo());
        t.println("Deactivated " + m.memberNo() + ".");
    }

    private void listMembers() {
        boolean inactive = t.choose("Include inactive", "no", "no", "yes").equals("yes");
        int page = 0;
        while (true) {
            Page<Member> p = app.memberService.listMembers(inactive, page);
            if (p.items().isEmpty()) {
                t.println("No members.");
                return;
            }
            List<List<String>> rows = new ArrayList<>();
            for (Member m : p.items()) {
                rows.add(List.of(m.memberNo(), m.name(), m.status().name()));
            }
            table(List.of("Member number", "Name", "Status"), rows);
            t.println("Page " + (p.pageIndex() + 1) + " of " + p.totalPages());
            if (!p.hasNext() && !p.hasPrevious()) {
                return;
            }
            String nav = t.ask((p.hasNext() ? "n = next, " : "") + (p.hasPrevious() ? "p = previous, " : "")
                    + "Enter = done").toLowerCase(Locale.ROOT);
            if (nav.equals("n") && p.hasNext()) {
                page++;
            } else if (nav.equals("p") && p.hasPrevious()) {
                page--;
            } else {
                return;
            }
        }
    }

    // ---- loans --------------------------------------------------------------------------------

    private void borrow() {
        Member m = app.memberService.findMember(t.ask("Member number"));
        Copy c = app.catalog.findCopy(t.ask("Inventory code"));
        Book b = app.catalog.findBook(c.bookId());
        LocalDate due = com.labnotebook.library.domain.LoanPolicy.dueDateFor(app.config.clock().today());
        t.println(m.name() + " (" + m.memberNo() + ") borrows \"" + b.title() + "\" copy " + c.inventoryCode()
                + ", due " + due + ".");
        if (!t.confirm("Confirm loan")) {
            t.println("No loan made.");
            return;
        }
        Loan loan = app.loanService.borrow(m.memberNo(), c.inventoryCode());
        t.println("Loan ID " + loan.id() + " created; due " + loan.dueDate() + ".");
    }

    private void returnCopy() {
        String code = t.ask("Inventory code");
        Copy c = app.catalog.findCopy(code);
        Book b = app.catalog.findBook(c.bookId());
        LoanSummary open = app.reports.copyHistory(c.inventoryCode()).stream().filter(LoanSummary::isActive)
                .findFirst().orElseThrow(() -> new ConflictException("copy " + c.inventoryCode()
                        + " has no open loan (already returned?)"));
        t.println("\"" + b.title() + "\" copy " + c.inventoryCode() + " lent to " + open.memberNo() + ", due "
                + open.dueDate() + ".");
        if (!t.confirm("Confirm return")) {
            t.println("Not returned.");
            return;
        }
        Loan loan = app.loanService.returnLoan(c.inventoryCode());
        t.println("Returned loan ID " + loan.id() + (loan.wasReturnedLate() ? " (late)." : " (on time)."));
    }

    private void renew() {
        Loan loan = app.loanService.findLoan(t.askId("Loan ID"));
        LocalDate newDue = com.labnotebook.library.domain.LoanPolicy.renewedDueDate(loan);
        t.println("Loan " + loan.id() + " is due " + loan.dueDate() + "; renewing moves it to " + newDue + ".");
        if (!t.confirm("Confirm renewal")) {
            t.println("Not renewed.");
            return;
        }
        Loan renewed = app.loanService.renewLoan(loan.id());
        t.println("Renewed; new due date " + renewed.dueDate() + ".");
    }

    // ---- reports ------------------------------------------------------------------------------

    private void reports() {
        submenu("Reports", "1 Active loans  2 Overdue  3 Member history  4 Inventory summary", c -> switch (c) {
            case "1" -> this::activeReport;
            case "2" -> this::overdueReport;
            case "3" -> this::historyReport;
            case "4" -> this::inventoryReport;
            default -> null;
        });
    }

    private void activeReport() {
        String member = t.ask("Member number (empty = all)");
        boolean overdueOnly = t.choose("Overdue only", "no", "no", "yes").equals("yes");
        LoanFilter filter = new LoanFilter(member.isEmpty() ? null : member, overdueOnly);
        printLoans(app.reports.activeLoans(filter), app.config.clock().today());
        offerExport(app.reports.activeLoansTable(filter));
    }

    private void overdueReport() {
        LocalDate asOf;
        while (true) {
            String raw = t.ask("As of date YYYY-MM-DD (empty = today)");
            if (raw.isEmpty()) {
                asOf = app.config.clock().today();
                break;
            }
            try {
                asOf = LocalDate.parse(raw);
                break;
            } catch (DateTimeParseException e) {
                t.println("Please use the form YYYY-MM-DD.");
            }
        }
        printLoans(app.reports.getOverdue(asOf), asOf);
        offerExport(app.reports.overdueTable(asOf));
    }

    private void historyReport() {
        String no = t.ask("Member number");
        printHistory(app.reports.memberHistory(no));
        offerExport(app.reports.memberHistoryTable(no));
    }

    private void printHistory(MemberHistory h) {
        t.println("Member " + h.memberNo() + " | " + h.memberName() + " | " + h.status());
        printLoans(h.loans(), app.config.clock().today());
    }

    private void inventoryReport() {
        InventorySummary s = app.reports.inventorySummary();
        List<List<String>> rows = new ArrayList<>();
        for (InventoryRow r : s.rows()) {
            rows.add(List.of(Long.toString(r.bookId()), r.title(), Integer.toString(r.available()),
                    Integer.toString(r.loaned()), Integer.toString(r.withdrawn()), r.archived() ? "yes" : "no"));
        }
        table(List.of("ID", "Title", "Available", "Loaned", "Withdrawn", "Archived"), rows);
        t.println("Totals: available " + s.totalAvailable() + ", loaned " + s.totalLoaned() + ", withdrawn "
                + s.totalWithdrawn() + ", copies " + s.totalCopies());
        offerExport(app.reports.inventoryTable());
    }

    private void printLoans(List<LoanSummary> loans, LocalDate today) {
        if (loans.isEmpty()) {
            t.println("No loans.");
            return;
        }
        List<List<String>> rows = new ArrayList<>();
        for (LoanSummary l : loans) {
            String state = l.isActive() ? (l.isOverdue(today) ? "OVERDUE " + l.daysLate(today) + "d" : "open")
                    : (l.wasReturnedLate() ? "returned late" : "returned");
            rows.add(List.of(Long.toString(l.loanId()), l.inventoryCode(), l.title(), l.memberNo(),
                    l.dueDate().toString(), state));
        }
        table(List.of("Loan", "Copy", "Title", "Member", "Due", "State"), rows);
    }

    private void offerExport(ReportTable table) {
        if (!t.confirm("Export this report to CSV")) {
            return;
        }
        Path target = app.exporter.targetFor(table);
        boolean overwrite = false;
        if (Files.exists(target)) {
            overwrite = t.confirm(target.getFileName() + " exists. Overwrite");
            if (!overwrite) {
                t.println("Not exported.");
                return;
            }
        }
        Path written = app.exporter.export(table, overwrite);
        t.println("Exported to " + written);
    }

    // ---- backup -------------------------------------------------------------------------------

    private void backup() {
        submenu("Backup/verify", "1 Backup  2 Verify database  3 Verify backup file  4 Restore into new file",
                c -> switch (c) {
                    case "1" -> this::doBackup;
                    case "2" -> () -> printReport(app.backups.verifyLive());
                    case "3" -> () -> printCheck(app.backups.verifyBackup(Path.of(t.ask("Backup file"))));
                    case "4" -> this::doRestore;
                    default -> null;
                });
    }

    private void doBackup() {
        Path target = Path.of(nonEmpty("Backup file"));
        boolean overwrite = false;
        if (app.backups.targetExists(target)) {
            overwrite = t.confirm(target + " exists. Overwrite");
            if (!overwrite) {
                t.println("No backup written.");
                return;
            }
        }
        var r = app.backups.backup(target, overwrite);
        t.println("Backup written: " + r.file());
        t.println("sha256 " + r.sha256() + " | counts " + new TreeMap<>(r.counts()));
    }

    private void doRestore() {
        Path source = Path.of(nonEmpty("Backup file"));
        Path dest = Path.of(nonEmpty("New database file (must not exist)"));
        if (!t.confirm("Restore " + source.getFileName() + " into new file " + dest)) {
            t.println("Not restored.");
            return;
        }
        var check = app.backups.restore(source, dest);
        t.println("Restored and verified: " + check.file() + ". The open database was not changed.");
    }

    private String nonEmpty(String prompt) {
        while (true) {
            String v = t.ask(prompt);
            if (!v.isEmpty()) {
                return v;
            }
            t.println("A value is required (or cancel).");
        }
    }

    private void printReport(IntegrityReport r) {
        Main.printReport(t.out(), r);
    }

    private void printCheck(com.labnotebook.library.application.BackupService.BackupCheck c) {
        Main.printCheck(t.out(), c);
    }

    // ---- output -------------------------------------------------------------------------------

    private static final int MAX_COL = 40;

    private void table(List<String> header, List<List<String>> rows) {
        int[] w = new int[header.size()];
        for (int i = 0; i < w.length; i++) {
            w[i] = width(header.get(i));
            for (List<String> r : rows) {
                w[i] = Math.max(w[i], Math.min(MAX_COL, width(r.get(i))));
            }
        }
        t.println(line(header, w));
        StringBuilder sep = new StringBuilder();
        for (int i = 0; i < w.length; i++) {
            sep.append(i == 0 ? "" : "-+-").append("-".repeat(w[i]));
        }
        t.println(sep.toString());
        for (List<String> r : rows) {
            t.println(line(r, w));
        }
    }

    private static String line(List<String> cells, int[] w) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < cells.size(); i++) {
            String c = Terminal.safe(cells.get(i)).replace('\n', ' ').replace('\t', ' ');
            if (width(c) > MAX_COL) {
                c = c.substring(0, c.offsetByCodePoints(0, MAX_COL - 1)) + "…";
            }
            sb.append(i == 0 ? "" : " | ").append(c).append(" ".repeat(Math.max(0, w[i] - width(c))));
        }
        return sb.toString().stripTrailing();
    }

    private static int width(String s) {
        return s.codePointCount(0, s.length());
    }
}
