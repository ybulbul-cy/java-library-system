package com.labnotebook.library.infrastructure.sqlite;

import com.labnotebook.library.domain.StorageException;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Applies versioned migrations from {@code db/migrations/index.txt}. Each
 * applied script is recorded with its SHA-256; a changed script, an unknown
 * newer version or a foreign database file stops startup.
 */
final class Migrator {
    static final String INDEX = "db/migrations/index.txt";
    private static final Pattern NAME = Pattern.compile("V(\\d{3})__([a-z0-9_]+)\\.sql");

    private final SqliteDatabase db;

    Migrator(SqliteDatabase db) {
        this.db = db;
    }

    record Migration(int version, String description, String sql, String checksum) {
    }

    static List<Migration> available() {
        List<Migration> list = new ArrayList<>();
        String index = resource(INDEX);
        int expected = 1;
        for (String line : index.split("\\R")) {
            String name = line.strip();
            if (name.isEmpty()) {
                continue;
            }
            Matcher m = NAME.matcher(name);
            if (!m.matches()) {
                throw new IllegalStateException("bad migration name: " + name);
            }
            int version = Integer.parseInt(m.group(1));
            if (version != expected++) {
                throw new IllegalStateException("migrations must be numbered consecutively: " + name);
            }
            String sql = resource("db/migrations/" + name);
            list.add(new Migration(version, m.group(2).replace('_', ' '), sql, sha256(sql)));
        }
        return List.copyOf(list);
    }

    static int latestVersion() {
        List<Migration> all = available();
        return all.isEmpty() ? 0 : all.get(all.size() - 1).version();
    }

    void migrate() {
        List<Migration> migrations = available();
        try (Connection c = db.connect(); Statement st = c.createStatement()) {
            try (ResultSet rs = st.executeQuery("PRAGMA journal_mode = WAL")) {
                rs.next();
            }
            st.execute("BEGIN IMMEDIATE");
            try {
                checkOwnership(st);
                st.execute("CREATE TABLE IF NOT EXISTS schema_version ("
                        + "version INTEGER PRIMARY KEY, description TEXT NOT NULL, "
                        + "applied_at TEXT NOT NULL, checksum TEXT NOT NULL) STRICT");
                int current = 0;
                try (ResultSet rs = st.executeQuery("SELECT version, checksum FROM schema_version ORDER BY version")) {
                    while (rs.next()) {
                        int v = rs.getInt(1);
                        if (v > migrations.size()) {
                            throw new StorageException("database schema version " + v
                                    + " is newer than this program supports (" + migrations.size() + ")");
                        }
                        if (!migrations.get(v - 1).checksum().equals(rs.getString(2))) {
                            throw new StorageException("migration V" + v + " checksum does not match the applied schema");
                        }
                        current = v;
                    }
                }
                for (Migration m : migrations) {
                    if (m.version() <= current) {
                        continue;
                    }
                    for (String sql : splitStatements(m.sql())) {
                        st.execute(sql);
                    }
                    try (PreparedStatement ps = c.prepareStatement(
                            "INSERT INTO schema_version (version, description, applied_at, checksum) VALUES (?, ?, ?, ?)")) {
                        ps.setInt(1, m.version());
                        ps.setString(2, m.description());
                        ps.setString(3, Times.format(Instant.now(Clock.systemUTC())));
                        ps.setString(4, m.checksum());
                        ps.executeUpdate();
                    }
                }
                st.execute("PRAGMA application_id = " + SqliteDatabase.APPLICATION_ID);
                st.execute("PRAGMA user_version = " + migrations.size());
                st.execute("COMMIT");
            } catch (RuntimeException | SQLException e) {
                try {
                    st.execute("ROLLBACK");
                } catch (SQLException rollbackFailure) {
                    e.addSuppressed(rollbackFailure);
                }
                throw e;
            }
        } catch (SQLException e) {
            throw SqlErrors.translate("database migration", e);
        }
    }

    private static void checkOwnership(Statement st) throws SQLException {
        int appId;
        try (ResultSet rs = st.executeQuery("PRAGMA application_id")) {
            rs.next();
            appId = rs.getInt(1);
        }
        if (appId == SqliteDatabase.APPLICATION_ID) {
            return;
        }
        int objects;
        try (ResultSet rs = st.executeQuery("SELECT count(*) FROM sqlite_schema WHERE name NOT LIKE 'sqlite_%'")) {
            rs.next();
            objects = rs.getInt(1);
        }
        if (appId != 0 || objects > 0) {
            throw new StorageException("the file is not a LAB NOTEBOOK library database; refusing to modify it");
        }
    }

    /**
     * Splits a script on ';' at end of line. CREATE TRIGGER bodies are kept
     * whole until a line that is exactly "END;". Line comments are dropped.
     */
    static List<String> splitStatements(String script) {
        List<String> out = new ArrayList<>();
        StringBuilder current = new StringBuilder();
        boolean inTrigger = false;
        for (String rawLine : script.split("\\R")) {
            String line = rawLine.strip();
            if (line.isEmpty() || line.startsWith("--")) {
                continue;
            }
            if (current.isEmpty() && line.toUpperCase(java.util.Locale.ROOT).startsWith("CREATE TRIGGER")) {
                inTrigger = true;
            }
            current.append(rawLine).append('\n');
            boolean end = inTrigger ? line.equalsIgnoreCase("END;") : line.endsWith(";");
            if (end) {
                out.add(current.toString().strip());
                current.setLength(0);
                inTrigger = false;
            }
        }
        if (!current.toString().isBlank()) {
            throw new IllegalStateException("migration script has an unterminated statement");
        }
        return out;
    }

    private static String resource(String path) {
        try (InputStream in = Migrator.class.getClassLoader().getResourceAsStream(path)) {
            if (in == null) {
                throw new IllegalStateException("missing resource " + path);
            }
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new IllegalStateException("cannot read resource " + path, e);
        }
    }

    static String sha256(String text) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(md.digest(text.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
