package com.labnotebook.library.domain;

import java.time.Year;

/** Validated data for creating or editing a title. */
public record BookInput(String title, String author, String isbn, String category, Integer year) {
    public static final int TITLE_MAX = 200;
    public static final int AUTHOR_MAX = 150;
    public static final int CATEGORY_MAX = 80;

    /** Validates raw operator input. {@code currentYear} comes from the injected clock. */
    public static BookInput of(String title, String author, String isbn, String category, String year,
                               Year currentYear) {
        String t = Text.required(title, "title", TITLE_MAX);
        String a = Text.required(author, "author", AUTHOR_MAX);
        String c = Text.required(category, "category", CATEGORY_MAX);
        String i = Isbn.normalize(isbn).orElse(null);
        Integer y = parseYear(year, currentYear);
        return new BookInput(t, a, i, c, y);
    }

    private static Integer parseYear(String raw, Year currentYear) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        int value;
        try {
            value = Integer.parseInt(raw.strip());
        } catch (NumberFormatException e) {
            throw new ValidationException("year must be a number");
        }
        int max = currentYear.getValue() + 1;
        if (value < 1 || value > max) {
            throw new ValidationException("year must be between 1 and " + max);
        }
        return value;
    }
}
