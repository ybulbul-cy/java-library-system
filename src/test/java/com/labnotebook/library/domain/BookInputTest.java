package com.labnotebook.library.domain;

import org.junit.jupiter.api.Test;

import java.time.Year;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

/** FR-02 validation. */
class BookInputTest {
    private static final Year NOW = Year.of(2026);

    @Test
    void validInput() {
        BookInput in = BookInput.of("T", "A", "0-306-40615-2", "C", "2027", NOW);
        assertEquals("9780306406157", in.isbn());
        assertEquals(2027, in.year());
    }

    @Test
    void optionalFields() {
        BookInput in = BookInput.of("T", "A", "", "C", " ", NOW);
        assertNull(in.isbn());
        assertNull(in.year());
    }

    @Test
    void boundaries() {
        BookInput.of("x".repeat(200), "y".repeat(150), null, "z".repeat(80), "1", NOW);
        assertThrows(ValidationException.class, () -> BookInput.of("x".repeat(201), "A", null, "C", null, NOW));
        assertThrows(ValidationException.class, () -> BookInput.of("T", "y".repeat(151), null, "C", null, NOW));
        assertThrows(ValidationException.class, () -> BookInput.of("T", "A", null, "z".repeat(81), null, NOW));
    }

    @Test
    void yearRange() {
        assertThrows(ValidationException.class, () -> BookInput.of("T", "A", null, "C", "0", NOW));
        assertThrows(ValidationException.class, () -> BookInput.of("T", "A", null, "C", "2028", NOW));
        assertThrows(ValidationException.class, () -> BookInput.of("T", "A", null, "C", "20x6", NOW));
    }

    @Test
    void requiredFields() {
        assertThrows(ValidationException.class, () -> BookInput.of("", "A", null, "C", null, NOW));
        assertThrows(ValidationException.class, () -> BookInput.of("T", "", null, "C", null, NOW));
        assertThrows(ValidationException.class, () -> BookInput.of("T", "A", null, "", null, NOW));
    }
}
