package com.labnotebook.library.domain;

import java.util.Optional;

/**
 * ISBN-10/13 normalisation and checksum validation. Valid ISBN-10 values are
 * stored in their canonical ISBN-13 form (978 prefix) so that the same edition
 * cannot be registered twice under two notations.
 */
public final class Isbn {
    private Isbn() {
    }

    /** Empty for blank input; otherwise a validated canonical ISBN-13. */
    public static Optional<String> normalize(String raw) {
        if (raw == null || raw.isBlank()) {
            return Optional.empty();
        }
        String compact = raw.replace(" ", "").replace("-", "").strip().toUpperCase(java.util.Locale.ROOT);
        if (compact.length() == 10 && compact.matches("[0-9]{9}[0-9X]")) {
            if (!validIsbn10(compact)) {
                throw new ValidationException("ISBN-10 checksum is invalid");
            }
            return Optional.of(toIsbn13(compact));
        }
        if (compact.length() == 13 && compact.matches("[0-9]{13}")) {
            if (!validIsbn13(compact)) {
                throw new ValidationException("ISBN-13 checksum is invalid");
            }
            return Optional.of(compact);
        }
        throw new ValidationException("ISBN must have 10 or 13 digits (hyphens and spaces allowed)");
    }

    static boolean validIsbn10(String isbn) {
        int sum = 0;
        for (int i = 0; i < 10; i++) {
            char c = isbn.charAt(i);
            int value = (c == 'X') ? 10 : c - '0';
            sum += value * (10 - i);
        }
        return sum % 11 == 0;
    }

    static boolean validIsbn13(String isbn) {
        return isbn13CheckDigit(isbn.substring(0, 12)) == isbn.charAt(12) - '0';
    }

    static String toIsbn13(String isbn10) {
        String body = "978" + isbn10.substring(0, 9);
        return body + isbn13CheckDigit(body);
    }

    private static int isbn13CheckDigit(String twelveDigits) {
        int sum = 0;
        for (int i = 0; i < 12; i++) {
            int d = twelveDigits.charAt(i) - '0';
            sum += (i % 2 == 0) ? d : d * 3;
        }
        return (10 - (sum % 10)) % 10;
    }
}
