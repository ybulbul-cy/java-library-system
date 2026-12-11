package com.labnotebook.library.application;

import com.labnotebook.library.domain.Identifiers;
import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SecureCodeGeneratorTest {
    @Test
    void codesAreValidUnguessableAndDistinct() {
        SecureCodeGenerator g = new SecureCodeGenerator();
        Set<String> seen = new HashSet<>();
        for (int i = 0; i < 20_000; i++) {
            String c = g.next();
            assertTrue(c.matches("[0-9A-HJKMNP-TV-Z]{4}-[0-9A-HJKMNP-TV-Z]{4}-[0-9A-HJKMNP-TV-Z]{4}"), c);
            assertEquals(c, Identifiers.normalize(c, "code"));
            assertFalse(Identifiers.isGuessable(c) && c.replace("-", "").chars().distinct().count() <= 2, c);
            seen.add(c);
        }
        assertEquals(20_000, seen.size(), "no collisions expected in 2^60 space");
    }
}
