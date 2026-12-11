package com.labnotebook.library.application;

import com.labnotebook.library.domain.ConflictException;
import com.labnotebook.library.domain.Copy;
import com.labnotebook.library.domain.Member;
import com.labnotebook.library.domain.MemberInput;
import com.labnotebook.library.domain.MemberStatus;
import com.labnotebook.library.domain.NotFoundException;
import com.labnotebook.library.domain.ValidationException;
import com.labnotebook.library.repository.AuditRepository.AuditEntry;
import com.labnotebook.library.support.TestLibrary;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** FR-06, FR-07, NFR-08 (no contact in audit). */
class MemberServiceTest {
    @TempDir
    Path dir;
    TestLibrary lib;
    MemberService members;

    @BeforeEach
    void setUp() {
        lib = TestLibrary.create(dir);
        members = lib.app.memberService;
    }

    @Test
    void fr06RegisterUniqueMemberNumber() {
        Member m = members.registerMember(MemberInput.of("hx4t-9pq2-zz7m", "Synthetic Reader", "contact-a@example.invalid"));
        assertEquals("HX4T-9PQ2-ZZ7M", m.memberNo());
        assertEquals(MemberStatus.ACTIVE, m.status());
        assertThrows(ConflictException.class,
                () -> members.registerMember(MemberInput.of("HX4T-9PQ2-ZZ7M", "Other", null)));
        assertThrows(ValidationException.class, () -> members.registerMember(MemberInput.of("x", "Short", null)));
        String generated = members.generateMemberNo(lib.app.codes);
        assertTrue(generated.matches("[0-9A-Z]{4}-[0-9A-Z]{4}-[0-9A-Z]{4}"));
    }

    @Test
    void generatorCollisionsAreRetriedAndFinallyRefused() {
        members.registerMember(MemberInput.of("FIXED-COLLIDE-1", "A", null));
        int[] calls = {0};
        CodeGenerator flaky = () -> calls[0]++ < 3 ? "FIXED-COLLIDE-1" : "FRESH-CODE-22";
        assertEquals("FRESH-CODE-22", members.generateMemberNo(flaky));
        assertThrows(ConflictException.class, () -> members.generateMemberNo(() -> "FIXED-COLLIDE-1"));
        lib.copy(lib.book("For copy code"));
    }

    @Test
    void fr07EditAndDeactivateBlocksBorrowButAllowsReturn() {
        Member m = lib.member("Soon Inactive");
        Copy c1 = lib.copy(lib.book("Return After Deactivation"));
        Copy c2 = lib.copy(lib.book("Blocked After Deactivation"));
        lib.app.loanService.borrow(m.memberNo(), c1.inventoryCode());

        Member edited = members.editMember(m.memberNo(), "Renamed Person", "  ");
        assertEquals("Renamed Person", edited.name());
        assertNull(edited.contact());
        assertEquals(m.memberNo(), edited.memberNo(), "member number never changes");

        Member inactive = members.deactivateMember(m.memberNo().toLowerCase());
        assertEquals(MemberStatus.INACTIVE, inactive.status());
        assertThrows(ConflictException.class, () -> members.deactivateMember(m.memberNo()));
        assertThrows(ConflictException.class, () -> lib.app.loanService.borrow(m.memberNo(), c2.inventoryCode()));
        long loanId = lib.app.reports.activeLoans(LoanFilter.all()).get(0).loanId();
        assertThrows(ConflictException.class, () -> lib.app.loanService.renewLoan(loanId));
        lib.app.loanService.returnLoan(c1.inventoryCode()); // returning is still allowed
        assertEquals(1, lib.app.reports.memberHistory(m.memberNo()).loans().size(), "history kept");
        assertThrows(NotFoundException.class, () -> members.deactivateMember("NO-SUCH-MEMBER"));
        assertThrows(NotFoundException.class, () -> members.editMember("NO-SUCH-MEMBER", "n", null));
    }

    @Test
    void listMembersPagesAndFiltersInactive() {
        for (int i = 0; i < 25; i++) {
            lib.member(String.format("Listed %02d", i));
        }
        Member gone = lib.member("Zz Inactive");
        members.deactivateMember(gone.memberNo());
        Page<Member> active = members.listMembers(false, 0);
        assertEquals(25, active.totalItems());
        assertEquals(20, active.items().size());
        assertTrue(active.hasNext());
        assertEquals(5, members.listMembers(false, 1).items().size());
        assertEquals(26, members.listMembers(true, 0).totalItems());
        assertFalse(members.listMembers(false, 1).hasNext());
        assertEquals(gone.memberNo(), members.findMember(gone.memberNo()).memberNo());
    }

    @Test
    void auditNeverContainsNameOrContact() {
        Member m = members.registerMember(MemberInput.of("PRIV-ACY-0001X", "Very Private Name", "secret-contact@example.invalid"));
        members.editMember(m.memberNo(), "Another Private Name", "other-secret@example.invalid");
        members.deactivateMember(m.memberNo());
        List<AuditEntry> entries = lib.app.tm.read(tx -> lib.app.audit.listForEntity(tx, "MEMBER", m.id()));
        assertEquals(List.of("MEMBER_REGISTERED", "MEMBER_UPDATED", "MEMBER_DEACTIVATED"),
                entries.stream().map(AuditEntry::action).toList());
        for (AuditEntry e : entries) {
            String d = String.valueOf(e.details());
            assertFalse(d.contains("Private") || d.contains("secret") || d.contains("@"), d);
        }
    }
}
