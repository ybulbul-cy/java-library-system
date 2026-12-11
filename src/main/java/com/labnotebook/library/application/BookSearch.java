package com.labnotebook.library.application;

/**
 * Search criteria. Sorting is chosen from a fixed allow-list ({@link Sort});
 * free text never reaches SQL as anything other than a bound parameter.
 */
public record BookSearch(String text, Availability availability, boolean includeArchived, Sort sort) {
    public static final int PAGE_SIZE = 20;

    public BookSearch {
        availability = availability == null ? Availability.ANY : availability;
        sort = sort == null ? Sort.TITLE : sort;
    }

    public static BookSearch of(String text) {
        return new BookSearch(text, Availability.ANY, false, Sort.TITLE);
    }

    public enum Availability {
        ANY, AVAILABLE_NOW, NONE_AVAILABLE
    }

    public enum Sort {
        TITLE, AUTHOR, YEAR, NEWEST
    }
}
