package com.labnotebook.library.architecture;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** NFR-06: layers stay separate; the domain has no JDBC. Checked on the source imports. */
class ArchitectureTest {
    private static final Path ROOT = Path.of("src/main/java/com/labnotebook/library");

    /** Forbidden import prefixes per package. */
    private static final Map<String, List<String>> RULES = Map.of(
            "domain", List.of("java.sql", "javax.sql", "org.sqlite", "com.labnotebook.library.application",
                    "com.labnotebook.library.repository", "com.labnotebook.library.infrastructure",
                    "com.labnotebook.library.cli", "com.labnotebook.library.config", "java.io", "java.nio"),
            "application", List.of("java.sql", "javax.sql", "org.sqlite", "com.labnotebook.library.infrastructure",
                    "com.labnotebook.library.cli"),
            "repository", List.of("java.sql", "javax.sql", "org.sqlite", "com.labnotebook.library.infrastructure",
                    "com.labnotebook.library.cli"),
            "config", List.of("java.sql", "com.labnotebook.library.infrastructure", "com.labnotebook.library.cli",
                    "com.labnotebook.library.application"),
            "infrastructure", List.of("com.labnotebook.library.cli"));

    @Test
    void layersOnlyDependInward() throws IOException {
        List<String> violations = new ArrayList<>();
        int checked = 0;
        for (Map.Entry<String, List<String>> rule : RULES.entrySet()) {
            try (Stream<Path> files = Files.walk(ROOT.resolve(rule.getKey()))) {
                for (Path f : files.filter(p -> p.toString().endsWith(".java")).toList()) {
                    checked++;
                    for (String line : Files.readAllLines(f)) {
                        String s = line.strip();
                        if (!s.startsWith("import ")) {
                            continue;
                        }
                        String imported = s.substring(7).replace("static ", "").replace(";", "").strip();
                        for (String banned : rule.getValue()) {
                            if (imported.startsWith(banned + ".") || imported.equals(banned)) {
                                violations.add(ROOT.relativize(f) + " imports " + imported);
                            }
                        }
                    }
                    String code = Files.readString(f);
                    for (String banned : rule.getValue()) {
                        if (banned.startsWith("com.") && code.contains(banned + ".") && !code.contains("package " + banned)) {
                            violations.add(ROOT.relativize(f) + " references " + banned + " by full name");
                        }
                    }
                }
            }
        }
        assertTrue(checked > 40, "sources found: " + checked);
        assertEquals(List.of(), violations);
    }

    @Test
    void onlyInfrastructureTouchesJdbc() throws IOException {
        List<String> users = new ArrayList<>();
        try (Stream<Path> files = Files.walk(ROOT)) {
            for (Path f : files.filter(p -> p.toString().endsWith(".java")).toList()) {
                if (Files.readString(f).contains("java.sql.")) {
                    users.add(ROOT.relativize(f).toString());
                }
            }
        }
        assertTrue(users.stream().allMatch(p -> p.startsWith("infrastructure/sqlite/")), users.toString());
    }
}
