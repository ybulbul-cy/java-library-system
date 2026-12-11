package com.labnotebook.library.application;

import com.labnotebook.library.domain.ConflictException;
import com.labnotebook.library.domain.Identifiers;
import com.labnotebook.library.domain.Member;
import com.labnotebook.library.support.TestLibrary;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** FR-20: demo data only into an empty database, synthetic, and with unpredictable identifiers. */
class DemoSeederTest {
    @TempDir
    Path dir;

    @Test
    void seedsOnlyEmptyDatabaseOnce() {
        TestLibrary lib = TestLibrary.create(dir);
        var r = lib.app.seeder.seed();
        assertEquals(6, r.members());
        assertThrows(ConflictException.class, () -> lib.app.seeder.seed());
        TestLibrary other = TestLibrary.create(dir.resolve("o"));
        other.book("Real data first");
        assertThrows(ConflictException.class, () -> other.app.seeder.seed());
        assertTrue(lib.app.reports.consistencyProblems().isEmpty());
        assertTrue(lib.app.backups.verifyLive().isHealthy());
    }

    @Test
    void identifiersAreRandomPerRunAndNotGuessable() {
        Set<String> first = memberNos(TestLibrary.create(dir.resolve("a")));
        Set<String> second = memberNos(TestLibrary.create(dir.resolve("b")));
        assertEquals(6, first.size());
        assertTrue(first.stream().noneMatch(second::contains), "two seeded databases share no member number");
        for (String no : first) {
            assertFalse(Identifiers.isGuessable(no), no);
            assertTrue(no.matches("[0-9A-Z]{4}-[0-9A-Z]{4}-[0-9A-Z]{4}"), no);
        }
    }

    @Test
    void demoContactsAreClearlySynthetic() {
        TestLibrary lib = TestLibrary.create(dir);
        lib.app.seeder.seed();
        List<Member> all = lib.app.memberService.listMembers(true, 0).items();
        for (Member m : all) {
            assertTrue(m.contact() == null || m.contact().endsWith(".invalid") || m.contact().startsWith("demo"),
                    String.valueOf(m.contact()));
        }
    }

    private static Set<String> memberNos(TestLibrary lib) {
        lib.app.seeder.seed();
        Set<String> out = new HashSet<>();
        lib.app.memberService.listMembers(true, 0).items().forEach(m -> out.add(m.memberNo()));
        return out;
    }
}
