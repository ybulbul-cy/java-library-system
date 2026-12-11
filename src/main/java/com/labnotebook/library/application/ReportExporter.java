package com.labnotebook.library.application;

import java.nio.file.Path;

/** Writes a report table to a file and returns its path. */
public interface ReportExporter {
    /**
     * @param overwrite when false, an existing file with the same name is a
     *                  {@link com.labnotebook.library.domain.ConflictException}
     */
    Path export(ReportTable table, boolean overwrite);

    /** The path {@link #export} would write for this table (used to ask before overwriting). */
    Path targetFor(ReportTable table);
}
