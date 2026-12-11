package com.labnotebook.library.domain;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

/** FR-06 validation. */
class MemberInputTest {
    @Test
    void validAndNormalised() {
        MemberInput m = MemberInput.of(" q7rk-22mz ", " Synthetic Person ", "");
        assertEquals("Q7RK-22MZ", m.memberNo());
        assertEquals("Synthetic Person", m.name());
        assertNull(m.contact());
    }

    @Test
    void lengthLimits() {
        MemberInput.of("ABC", "n".repeat(120), "c".repeat(120));
        assertThrows(ValidationException.class, () -> MemberInput.of("ABC", "n".repeat(121), null));
        assertThrows(ValidationException.class, () -> MemberInput.of("ABC", "n", "c".repeat(121)));
        assertThrows(ValidationException.class, () -> MemberInput.of("AB", "n", null));
        assertThrows(ValidationException.class, () -> MemberInput.of("ABC", " ", null));
    }
}
