package com.labnotebook.library.domain;

import java.text.Normalizer;

/** Validation and normalisation of free text (Unicode aware). */
public final class Text {
    private Text() {
    }

    /**
     * Trims, NFC-normalises and validates a required text field.
     * Length is counted in Unicode code points, matching SQLite's length().
     */
    public static String required(String raw, String field, int maxLength) {
        String value = clean(raw);
        if (value == null || value.isEmpty()) {
            throw new ValidationException(field + " is required");
        }
        checkLength(value, field, maxLength);
        return value;
    }

    /** Like {@link #required} but blank input yields {@code null}. */
    public static String optional(String raw, String field, int maxLength) {
        String value = clean(raw);
        if (value == null || value.isEmpty()) {
            return null;
        }
        checkLength(value, field, maxLength);
        return value;
    }

    /** Lower-cased, NFKC-normalised key used for case-insensitive Unicode search. */
    public static String searchKey(String value) {
        if (value == null) {
            return "";
        }
        return Normalizer.normalize(value, Normalizer.Form.NFKC).toLowerCase(java.util.Locale.ROOT);
    }

    private static String clean(String raw) {
        if (raw == null) {
            return null;
        }
        String value = Normalizer.normalize(raw.strip(), Normalizer.Form.NFC);
        for (int i = 0; i < value.length(); ) {
            int cp = value.codePointAt(i);
            if (Character.isISOControl(cp) || cp == 0x2028 || cp == 0x2029) {
                throw new ValidationException("text contains control characters");
            }
            i += Character.charCount(cp);
        }
        return value;
    }

    private static void checkLength(String value, String field, int maxLength) {
        int length = value.codePointCount(0, value.length());
        if (length > maxLength) {
            throw new ValidationException(field + " must be at most " + maxLength + " characters");
        }
    }
}
