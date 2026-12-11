package com.labnotebook.library.infrastructure;

import com.labnotebook.library.domain.Book;
import com.labnotebook.library.domain.Copy;
import com.labnotebook.library.domain.Member;
import com.labnotebook.library.support.TestLibrary;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** NFR-01: the database itself enforces FK, UNIQUE, CHECK and history-protection rules. */
class SchemaConstraintTest {
    @TempDir
    Path dir;
    TestLibrary lib;
    Book book;
    Copy copy;
    Member member;

    @BeforeEach
    void setUp() {
        lib = TestLibrary.create(dir);
        book = lib.book("Constraint Title");
        copy = lib.copy(book);
        member = lib.member("Constraint Person");
    }

    private void fails(String sql) throws Exception {
        try (Connection c = lib.rawConnection(); Statement st = c.createStatement()) {
            SQLException e = assertThrows(SQLException.class, () -> st.execute(sql), sql);
            assertTrue(e.getMessage() != null);
        }
    }

    @Test
    void foreignKeys() throws Exception {
        fails("INSERT INTO copies (book_id, inventory_code, status, created_at) VALUES (999999, 'ZZZ-1', 'AVAILABLE', 'x')");
        fails("INSERT INTO loans (copy_id, member_id, borrowed_at, due_date) VALUES (999999, " + member.id()
                + ", 'x', '2026-01-01')");
    }

    @Test
    void uniqueAndChecks() throws Exception {
        fails("INSERT INTO copies (book_id, inventory_code, status, created_at) VALUES (" + book.id() + ", '"
                + copy.inventoryCode() + "', 'AVAILABLE', 'x')");
        fails("INSERT INTO copies (book_id, inventory_code, status, created_at) VALUES (" + book.id()
                + ", 'lower-case', 'AVAILABLE', 'x')");
        fails("INSERT INTO copies (book_id, inventory_code, status, created_at) VALUES (" + book.id()
                + ", 'OK-CODE-9', 'LOST', 'x')");
        fails("INSERT INTO members (member_no, name, status, created_at, updated_at) VALUES ('"
                + member.memberNo() + "', 'n', 'ACTIVE', 'x', 'x')");
        fails("INSERT INTO books (isbn, title, author, category, search_key, created_at, updated_at) "
                + "VALUES ('123', 't', 'a', 'c', 'k', 'x', 'x')");
        fails("INSERT INTO books (title, author, category, search_key, created_at, updated_at) "
                + "VALUES ('', 'a', 'c', 'k', 'x', 'x')");
        fails("UPDATE copies SET status = 'WITHDRAWN' WHERE id = " + copy.id()); // withdrawn_at must be set too
    }

    @Test
    void onlyOneOpenLoanPerCopy() throws Exception {
        lib.app.loanService.borrow(member.memberNo(), copy.inventoryCode());
        Member other = lib.member("Second Person");
        fails("INSERT INTO loans (copy_id, member_id, borrowed_at, due_date) VALUES (" + copy.id() + ", "
                + other.id() + ", '2026-03-10T07:00:00.000000Z', '2026-03-24')");
        fails("UPDATE loans SET renewal_count = 2");
    }

    @Test
    void historyCannotBeDeletedOrRewritten() throws Exception {
        lib.app.loanService.borrow(member.memberNo(), copy.inventoryCode());
        fails("DELETE FROM loans");
        fails("DELETE FROM members");
        fails("DELETE FROM copies");
        fails("DELETE FROM books");
        fails("DELETE FROM audit_events");
        fails("UPDATE audit_events SET details = 'x'");
        fails("UPDATE copies SET inventory_code = 'NEW-CODE-1'");
        fails("UPDATE members SET member_no = 'NEW-NO-1'");
        fails("UPDATE loans SET member_id = member_id + 1");
    }

    @Test
    void withdrawnCopyCannotBeReinstated() throws Exception {
        lib.app.catalog.withdrawCopy(copy.inventoryCode());
        fails("UPDATE copies SET status = 'AVAILABLE', withdrawn_at = NULL WHERE id = " + copy.id());
    }
}
