package com.labnotebook.library.application;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** A report ready for export: a name, metadata (filters, timestamps), a header and rows of text cells. */
public record ReportTable(String name, Map<String, String> metadata, List<String> header, List<List<String>> rows) {
    public ReportTable {
        if (!name.matches("[a-z0-9-]{1,40}")) {
            throw new IllegalArgumentException("report name must be a fixed lower-case identifier");
        }
        metadata = java.util.Collections.unmodifiableMap(new LinkedHashMap<>(metadata));
        header = List.copyOf(header);
        rows = rows.stream().map(List::copyOf).toList();
    }
}
