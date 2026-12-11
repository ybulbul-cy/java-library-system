package com.labnotebook.library.application;

import java.util.List;

/** Inventory report: rows per title plus totals per copy status. */
public record InventorySummary(List<InventoryRow> rows, int totalAvailable, int totalLoaned, int totalWithdrawn) {
    public InventorySummary {
        rows = List.copyOf(rows);
    }

    public static InventorySummary of(List<InventoryRow> rows) {
        int a = 0;
        int l = 0;
        int w = 0;
        for (InventoryRow r : rows) {
            a += r.available();
            l += r.loaned();
            w += r.withdrawn();
        }
        return new InventorySummary(rows, a, l, w);
    }

    public int totalCopies() {
        return totalAvailable + totalLoaned + totalWithdrawn;
    }
}
