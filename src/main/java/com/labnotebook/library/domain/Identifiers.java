package com.labnotebook.library.domain;

import java.util.Locale;
import java.util.regex.Pattern;

/** Rules for operator-visible identifiers: inventory codes and member numbers. */
public final class Identifiers {
    public static final int MIN_LENGTH = 3;
    public static final int MAX_LENGTH = 32;
    private static final Pattern ALLOWED = Pattern.compile("[A-Z0-9-]{3,32}");
    private static final Pattern DIGITS = Pattern.compile("[0-9-]+");

    private Identifiers() {
    }

    /** Trims, upper-cases (ASCII) and validates {@code [A-Z0-9-]{3,32}}. */
    public static String normalize(String raw, String field) {
        if (raw == null || raw.isBlank()) {
            throw new ValidationException(field + " is required");
        }
        String value = raw.strip().toUpperCase(Locale.ROOT);
        if (!ALLOWED.matcher(value).matches()) {
            throw new ValidationException(field + " must be 3-32 characters of A-Z, 0-9 or '-'");
        }
        return value;
    }

    /**
     * True when a manually chosen identifier is easy to guess: shorter than 8
     * characters, digits only, or a single repeated character. Such values are
     * valid per the SRS but the CLI asks for explicit confirmation.
     */
    public static boolean isGuessable(String normalized) {
        if (normalized.length() < 8 || DIGITS.matcher(normalized).matches()) {
            return true;
        }
        String compact = normalized.replace("-", "");
        return compact.chars().distinct().count() <= 2;
    }
}
