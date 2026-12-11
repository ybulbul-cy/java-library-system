package com.labnotebook.library.application;

import java.util.List;
import java.util.Map;

/** Result of database verification: SQLite integrity, foreign keys and loan/copy consistency. */
public record IntegrityReport(String integrityCheck, List<String> foreignKeyViolations,
                              List<String> consistencyProblems, int schemaVersion, Map<String, Long> counts) {
    public IntegrityReport {
        foreignKeyViolations = List.copyOf(foreignKeyViolations);
        consistencyProblems = List.copyOf(consistencyProblems);
        counts = Map.copyOf(counts);
    }

    public boolean isHealthy() {
        return "ok".equals(integrityCheck) && foreignKeyViolations.isEmpty() && consistencyProblems.isEmpty();
    }
}
