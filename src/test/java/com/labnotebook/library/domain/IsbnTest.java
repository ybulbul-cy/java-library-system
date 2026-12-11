package com.labnotebook.library.domain;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** TC-02 (checksum part). */
class IsbnTest {
    @Test
    void validIsbn13WithHyphensAndSpacesIsNormalised() {
        assertEquals("9780306406157", Isbn.normalize(" 978-0-306 40615-7 ").orElseThrow());
    }

    @Test
    void validIsbn10IsConvertedToCanonicalIsbn13() {
        assertEquals("9780306406157", Isbn.normalize("0-306-40615-2").orElseThrow());
    }

    @Test
    void isbn10WithXCheckDigitIsAccepted() {
        // 0-8044-2957-X is a valid ISBN-10 (check digit X = 10)
        assertEquals("9780804429573", Isbn.normalize("0-8044-2957-x").orElseThrow());
    }

    @Test
    void blankIsbnIsOptional() {
        assertTrue(Isbn.normalize("   ").isEmpty());
        assertTrue(Isbn.normalize(null).isEmpty());
    }

    @ParameterizedTest
    @ValueSource(strings = {"978-0-306-40615-8", "0-306-40615-3", "123", "97803064061570", "ABCDEFGHIJ",
        "978030640615X", "X306406152"})
    void invalidIsbnIsRejected(String raw) {
        assertThrows(ValidationException.class, () -> Isbn.normalize(raw));
    }
}
