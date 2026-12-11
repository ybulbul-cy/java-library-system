package com.labnotebook.library.domain;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class IdentifiersTest {
    @Test
    void normalisesToUpperCaseAndTrims() {
        assertEquals("K7Q2-X9TP", Identifiers.normalize("  k7q2-x9tp ", "code"));
    }

    @Test
    void acceptsBoundaryLengths() {
        assertEquals("AB1", Identifiers.normalize("ab1", "code"));
        assertEquals("A".repeat(32), Identifiers.normalize("a".repeat(32), "code"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "  ", "AB", "ABCDEFGHIJKLMNOPQRSTUVWXYZ0123456", "AB C1", "AB_C1", "ÄBC1", "AB;1",
        "AB'1", "١٢٣٤"})
    void rejectsInvalid(String raw) {
        assertThrows(ValidationException.class, () -> Identifiers.normalize(raw, "code"));
    }

    @Test
    void rejectsNull() {
        assertThrows(ValidationException.class, () -> Identifiers.normalize(null, "code"));
    }

    @Test
    void flagsGuessableValues() {
        assertTrue(Identifiers.isGuessable("M001"));
        assertTrue(Identifiers.isGuessable("12345678"));
        assertTrue(Identifiers.isGuessable("AAAA-AAAA"));
        assertTrue(Identifiers.isGuessable("ABAB-ABAB"));
        assertFalse(Identifiers.isGuessable("7QK2-M9TX-4HZD"));
    }
}
