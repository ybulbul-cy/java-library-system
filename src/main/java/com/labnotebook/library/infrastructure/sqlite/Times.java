package com.labnotebook.library.infrastructure.sqlite;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;

/** Fixed-width ISO-8601 encodings so that stored text sorts chronologically. */
final class Times {
    private static final DateTimeFormatter INSTANT =
            DateTimeFormatter.ofPattern("uuuu-MM-dd'T'HH:mm:ss.SSSSSS'Z'").withZone(ZoneOffset.UTC);

    private Times() {
    }

    static String format(Instant instant) {
        return instant == null ? null : INSTANT.format(instant);
    }

    static Instant parseInstant(String text) {
        return text == null ? null : Instant.parse(text);
    }

    static String format(LocalDate date) {
        return date == null ? null : date.toString();
    }

    static LocalDate parseDate(String text) {
        return text == null ? null : LocalDate.parse(text);
    }
}
