package com.labnotebook.library.application;

/** Per-title copy counts by status. */
public record InventoryRow(long bookId, String title, String category, boolean archived, int available,
                           int loaned, int withdrawn) {
    public int total() {
        return available + loaned + withdrawn;
    }
}
