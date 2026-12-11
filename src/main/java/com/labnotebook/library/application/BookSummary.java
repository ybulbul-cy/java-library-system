package com.labnotebook.library.application;

/** Search result row. */
public record BookSummary(long id, String isbn, String title, String author, String category, Integer year,
                          boolean archived, int availableCopies, int loanedCopies, int withdrawnCopies) {
}
