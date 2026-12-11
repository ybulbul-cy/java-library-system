package com.labnotebook.library.infrastructure.sqlite;

import com.labnotebook.library.application.IntegrityReport;
import com.labnotebook.library.domain.StorageException;
import com.labnotebook.library.repository.DatabaseMaintenance;

import java.nio.file.Path;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * SQLite-specific maintenance. Snapshots use {@code VACUUM INTO}, which reads
 * the database inside one read transaction, so the copy is consistent even
 * while the live file is in use. The snapshot is switched to rollback-journal
 * mode so it is a single self-contained file.
 */
public final class SqliteMaintenance implements DatabaseMaintenance {
    private final SqliteDatabase live;

    public SqliteMaintenance(SqliteDatabase live) {
        this.live = live;
    }

    @Override
    public Path databaseFile() {
        return live.file();
    }

    @Override
    public void snapshotTo(Path target) {
        try (Connection c = live.connect(); PreparedStatement ps = c.prepareStatement("VACUUM INTO ?")) {
            ps.setString(1, target.toAbsolutePath().toString());
            ps.executeUpdate();
        } catch (SQLException e) {
            throw SqlErrors.translate("backup", e);
        }
        SqliteDatabase snapshot;
        try {
            snapshot = openForRewrite(target);
            try (Connection c = snapshot.connect(); Statement st = c.createStatement()) {
                try (ResultSet rs = st.executeQuery("PRAGMA journal_mode = DELETE")) {
                    rs.next();
                }
            }
        } catch (SQLException e) {
            throw SqlErrors.translate("backup finalisation", e);
        }
    }

    private static SqliteDatabase openForRewrite(Path file) {
        return SqliteDatabase.openExistingWritable(file);
    }

    @Override
    public IntegrityReport verifyLive() {
        return verify(live);
    }

    @Override
    public IntegrityReport verifyFile(Path file) {
        return verify(SqliteDatabase.openExistingReadOnly(file));
    }

    static IntegrityReport verify(SqliteDatabase db) {
        try (Connection c = db.connect(); Statement st = c.createStatement()) {
            int appId = singleInt(st, "PRAGMA application_id");
            if (appId != SqliteDatabase.APPLICATION_ID) {
                throw new StorageException("the file is not a LAB NOTEBOOK library database");
            }
            st.execute("BEGIN DEFERRED");
            try {
                List<String> integrity = new ArrayList<>();
                try (ResultSet rs = st.executeQuery("PRAGMA integrity_check")) {
                    while (rs.next()) {
                        integrity.add(rs.getString(1));
                    }
                }
                List<String> fk = new ArrayList<>();
                try (ResultSet rs = st.executeQuery("PRAGMA foreign_key_check")) {
                    while (rs.next()) {
                        fk.add(rs.getString(1) + " row " + rs.getLong(2) + " references missing " + rs.getString(3));
                    }
                }
                int version = singleInt(st, "SELECT coalesce(max(version), 0) FROM schema_version");
                SqliteTx tx = new SqliteTx(c);
                SqliteReportRepository reports = new SqliteReportRepository();
                List<String> consistency = reports.consistencyProblems(tx);
                Map<String, Long> counts = reports.tableCounts(tx);
                String integrityText = String.join("; ", integrity);
                return new IntegrityReport(integrityText, fk, consistency, version, counts);
            } finally {
                st.execute("COMMIT");
            }
        } catch (SQLException e) {
            throw SqlErrors.translate("verification", e);
        }
    }

    private static int singleInt(Statement st, String sql) throws SQLException {
        try (ResultSet rs = st.executeQuery(sql)) {
            return rs.next() ? rs.getInt(1) : 0;
        }
    }
}
