package com.labnotebook.library.infrastructure.csv;

import com.labnotebook.library.application.ReportExporter;
import com.labnotebook.library.application.ReportTable;
import com.labnotebook.library.application.SecureFiles;
import com.labnotebook.library.config.AppClock;
import com.labnotebook.library.domain.ConflictException;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Map;

/**
 * RFC 4180 style CSV: UTF-8 with BOM (so spreadsheet tools read Arabic
 * correctly), CRLF line ends, every field quoted, embedded quotes doubled.
 * Cells that a spreadsheet could execute as a formula are neutralised with a
 * leading apostrophe. Metadata (report, timestamps, filters) is written as
 * leading {@code #} comment lines. Files are owner-only and written via a temp
 * file and atomic rename.
 */
public final class CsvExporter implements ReportExporter {
    private static final DateTimeFormatter STAMP =
            DateTimeFormatter.ofPattern("uuuuMMdd'T'HHmmss'Z'").withZone(ZoneOffset.UTC);
    private static final String BOM = "﻿";

    private final Path directory;
    private final AppClock clock;

    public CsvExporter(Path directory, AppClock clock) {
        this.directory = directory.toAbsolutePath().normalize();
        this.clock = clock;
    }

    @Override
    public Path targetFor(ReportTable table) {
        return directory.resolve(table.name() + "-" + STAMP.format(clock.now()) + ".csv");
    }

    @Override
    public Path export(ReportTable table, boolean overwrite) {
        SecureFiles.ensureDirectory(directory);
        Path target = targetFor(table);
        if (Files.exists(target) && !overwrite) {
            throw new ConflictException("export file " + target.getFileName() + " already exists");
        }
        SecureFiles.writeAtomically(target, render(table).getBytes(StandardCharsets.UTF_8), overwrite);
        return target;
    }

    public static String render(ReportTable table) {
        StringBuilder sb = new StringBuilder(BOM);
        for (Map.Entry<String, String> e : table.metadata().entrySet()) {
            sb.append("# ").append(e.getKey()).append('=').append(oneLine(e.getValue())).append("\r\n");
        }
        appendRow(sb, table.header());
        for (List<String> row : table.rows()) {
            appendRow(sb, row);
        }
        return sb.toString();
    }

    private static void appendRow(StringBuilder sb, List<String> cells) {
        for (int i = 0; i < cells.size(); i++) {
            if (i > 0) {
                sb.append(',');
            }
            sb.append(quote(neutralize(cells.get(i))));
        }
        sb.append("\r\n");
    }

    /**
     * Prefixes an apostrophe when the first non-blank character could start a
     * formula: = + - @ (ASCII or full-width), or the cell starts with a tab,
     * carriage return or line feed.
     */
    public static String neutralize(String cell) {
        if (cell == null || cell.isEmpty()) {
            return cell == null ? "" : cell;
        }
        char first = cell.charAt(0);
        if (first == '\t' || first == '\r' || first == '\n') {
            return "'" + cell;
        }
        String trimmed = cell.stripLeading();
        if (trimmed.isEmpty()) {
            return cell;
        }
        char c = trimmed.charAt(0);
        if (c == '=' || c == '+' || c == '-' || c == '@' || c == '＝' || c == '＋' || c == '－'
                || c == '＠') {
            return "'" + cell;
        }
        return cell;
    }

    static String quote(String cell) {
        return "\"" + cell.replace("\"", "\"\"") + "\"";
    }

    private static String oneLine(String v) {
        return v == null ? "" : v.replaceAll("[\\r\\n]", " ");
    }
}
