package com.labnotebook.library.application;

import java.util.List;

/** One page of results; {@code pageIndex} is zero-based. */
public record Page<T>(List<T> items, int pageIndex, int pageSize, long totalItems) {
    public Page {
        items = List.copyOf(items);
    }

    public boolean hasNext() {
        return (long) (pageIndex + 1) * pageSize < totalItems;
    }

    public boolean hasPrevious() {
        return pageIndex > 0;
    }

    public int totalPages() {
        return (int) Math.max(1, (totalItems + pageSize - 1) / pageSize);
    }
}
