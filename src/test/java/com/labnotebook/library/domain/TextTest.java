package com.labnotebook.library.domain;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

class TextTest {
    @Test
    void trimsAndKeepsUnicode() {
        assertEquals("حديقة الأرقام", Text.required("  حديقة الأرقام ", "title", 200));
    }

    @Test
    void lengthIsCountedInCodePoints() {
        String emoji = "📚"; // one code point, two UTF-16 units
        assertEquals(emoji.repeat(5), Text.required(emoji.repeat(5), "t", 5));
        assertThrows(ValidationException.class, () -> Text.required(emoji.repeat(6), "t", 5));
    }

    @Test
    void requiredRejectsBlankAndControlCharacters() {
        assertThrows(ValidationException.class, () -> Text.required("   ", "t", 5));
        assertThrows(ValidationException.class, () -> Text.required(null, "t", 5));
        assertThrows(ValidationException.class, () -> Text.required("a\u0000b", "t", 5));
        assertThrows(ValidationException.class, () -> Text.required("a\nb", "t", 5));
    }

    @Test
    void optionalBlankIsNull() {
        assertNull(Text.optional("  ", "c", 10));
        assertNull(Text.optional(null, "c", 10));
        assertEquals("x", Text.optional(" x ", "c", 10));
    }

    @Test
    void searchKeyIsCaseAndWidthInsensitive() {
        assertEquals(Text.searchKey("élan"), Text.searchKey("ÉLAN"));
        assertEquals(Text.searchKey("abc"), Text.searchKey("ＡＢＣ"));
        assertEquals("", Text.searchKey(null));
    }
}
