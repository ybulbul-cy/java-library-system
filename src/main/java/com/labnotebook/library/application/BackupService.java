package com.labnotebook.library.application;

import com.labnotebook.library.config.AppClock;
import com.labnotebook.library.domain.ConflictException;
import com.labnotebook.library.domain.NotFoundException;
import com.labnotebook.library.domain.StorageException;
import com.labnotebook.library.domain.ValidationException;
import com.labnotebook.library.repository.DatabaseMaintenance;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * Backup, verification and restore (FR-18). A backup is a consistent SQLite
 * snapshot plus two sidecar files: {@code <name>.sha256} (sha256sum format)
 * and {@code <name>.manifest} (checksum, schema version and row counts).
 * Restore always writes a NEW database file; it never replaces a live one.
 */
public final class BackupService {
    static final String FORMAT = "lab-notebook-library-backup/1";

    private final DatabaseMaintenance maintenance;
    private final AppClock clock;

    public BackupService(DatabaseMaintenance maintenance, AppClock clock) {
        this.maintenance = maintenance;
        this.clock = clock;
    }

    public record BackupResult(Path file, String sha256, int schemaVersion, Map<String, Long> counts) {
    }

    public record BackupCheck(Path file, boolean checksumMatches, boolean countsMatch, IntegrityReport report) {
        public boolean isValid() {
            return checksumMatches && countsMatch && report.isHealthy();
        }
    }

    public static Path manifestOf(Path backup) {
        return backup.resolveSibling(backup.getFileName() + ".manifest");
    }

    public static Path checksumOf(Path backup) {
        return backup.resolveSibling(backup.getFileName() + ".sha256");
    }

    public IntegrityReport verifyLive() {
        return maintenance.verifyLive();
    }

    public boolean targetExists(Path target) {
        return Files.exists(target.toAbsolutePath().normalize());
    }

    public BackupResult backup(Path target, boolean overwrite) {
        Path dest = target.toAbsolutePath().normalize();
        Path live = maintenance.databaseFile();
        if (SecureFiles.sameFile(dest, live) || dest.getFileName().toString().startsWith(live.getFileName() + "-")
                && dest.getParent().equals(live.getParent())) {
            throw new ValidationException("backup target must not be the live database or its journal files");
        }
        if (Files.isDirectory(dest)) {
            throw new ValidationException("backup target is a directory; give a file name");
        }
        if (Files.exists(dest) && !overwrite) {
            throw new ConflictException("backup file already exists; confirm overwrite or choose another name");
        }
        SecureFiles.ensureDirectory(dest.getParent());
        Path temp = SecureFiles.tempSibling(dest);
        try {
            SecureFiles.createOwnerOnly(temp); // VACUUM INTO accepts an existing empty file
            maintenance.snapshotTo(temp);
            SecureFiles.restrictToOwner(temp);
            IntegrityReport report = maintenance.verifyFile(temp);
            if (!report.isHealthy()) {
                throw new StorageException("snapshot failed verification: " + summary(report));
            }
            String sha = SecureFiles.sha256(temp);
            SecureFiles.atomicMove(temp, dest, overwrite);
            writeSidecars(dest, sha, report);
            return new BackupResult(dest, sha, report.schemaVersion(), report.counts());
        } finally {
            SecureFiles.deleteQuietly(temp);
        }
    }

    public BackupCheck verifyBackup(Path backup) {
        Path file = backup.toAbsolutePath().normalize();
        if (!Files.isRegularFile(file)) {
            throw new NotFoundException("backup file not found");
        }
        Map<String, String> manifest = readManifest(file);
        String actual = SecureFiles.sha256(file);
        boolean checksumOk = actual.equals(manifest.get("sha256")) && actual.equals(readChecksumFile(file));
        IntegrityReport report = maintenance.verifyFile(file);
        boolean countsOk = countsMatch(manifest, report);
        return new BackupCheck(file, checksumOk, countsOk, report);
    }

    /** Restores {@code backup} into the new file {@code newDatabase}; refuses to overwrite anything. */
    public BackupCheck restore(Path backup, Path newDatabase) {
        Path source = backup.toAbsolutePath().normalize();
        Path dest = newDatabase.toAbsolutePath().normalize();
        if (Files.exists(dest)) {
            throw new ConflictException("restore target already exists; restore only into a new file");
        }
        Path live = maintenance.databaseFile();
        if (live != null && SecureFiles.sameFile(dest, live)) {
            throw new ValidationException("restore target must not be the live database");
        }
        BackupCheck before = verifyBackup(source);
        if (!before.checksumMatches()) {
            throw new StorageException("backup checksum does not match its manifest; refusing to restore");
        }
        if (!before.isValid()) {
            throw new StorageException("backup failed verification; refusing to restore");
        }
        Map<String, String> manifest = readManifest(source);
        SecureFiles.ensureDirectory(dest.getParent());
        Path temp = SecureFiles.tempSibling(dest);
        try {
            SecureFiles.createOwnerOnly(temp);
            SecureFiles.copyInto(source, temp);
            if (!manifest.get("sha256").equals(SecureFiles.sha256(temp))) {
                throw new StorageException("copied file checksum mismatch");
            }
            IntegrityReport report = maintenance.verifyFile(temp);
            boolean countsOk = countsMatch(manifest, report);
            if (!report.isHealthy() || !countsOk) {
                throw new StorageException("restored copy failed verification: " + summary(report));
            }
            SecureFiles.atomicMove(temp, dest, false);
            return new BackupCheck(dest, true, true, report);
        } finally {
            SecureFiles.deleteQuietly(temp);
        }
    }

    private void writeSidecars(Path dest, String sha, IntegrityReport report) {
        StringBuilder m = new StringBuilder();
        m.append("format=").append(FORMAT).append('\n');
        m.append("created_at_utc=").append(clock.now()).append('\n');
        m.append("file=").append(dest.getFileName()).append('\n');
        m.append("sha256=").append(sha).append('\n');
        m.append("schema_version=").append(report.schemaVersion()).append('\n');
        for (Map.Entry<String, Long> e : new TreeMap<>(report.counts()).entrySet()) {
            m.append("count.").append(e.getKey()).append('=').append(e.getValue()).append('\n');
        }
        SecureFiles.writeTextAtomically(manifestOf(dest), m.toString(), true);
        SecureFiles.writeTextAtomically(checksumOf(dest), sha + "  " + dest.getFileName() + "\n", true);
    }

    static Map<String, String> readManifest(Path backup) {
        Path manifest = manifestOf(backup);
        if (!Files.isRegularFile(manifest)) {
            throw new NotFoundException("backup manifest " + manifest.getFileName() + " not found");
        }
        Map<String, String> values = new LinkedHashMap<>();
        try {
            List<String> lines = Files.readAllLines(manifest, StandardCharsets.UTF_8);
            for (String line : lines) {
                int eq = line.indexOf('=');
                if (eq > 0) {
                    values.put(line.substring(0, eq).strip(), line.substring(eq + 1).strip());
                }
            }
        } catch (IOException e) {
            throw new StorageException("cannot read backup manifest", e);
        }
        if (!FORMAT.equals(values.get("format")) || values.get("sha256") == null) {
            throw new StorageException("backup manifest is not in the expected format");
        }
        return values;
    }

    private static String readChecksumFile(Path backup) {
        Path f = checksumOf(backup);
        if (!Files.isRegularFile(f)) {
            return null;
        }
        try {
            String text = Files.readString(f, StandardCharsets.UTF_8).strip();
            int space = text.indexOf(' ');
            return space > 0 ? text.substring(0, space) : text;
        } catch (IOException e) {
            throw new StorageException("cannot read checksum file", e);
        }
    }

    private static boolean countsMatch(Map<String, String> manifest, IntegrityReport report) {
        if (!Integer.toString(report.schemaVersion()).equals(manifest.get("schema_version"))) {
            return false;
        }
        for (Map.Entry<String, Long> e : report.counts().entrySet()) {
            if (!Long.toString(e.getValue()).equals(manifest.get("count." + e.getKey()))) {
                return false;
            }
        }
        long expectedEntries = manifest.keySet().stream().filter(k -> k.startsWith("count.")).count();
        return expectedEntries == report.counts().size();
    }

    private static String summary(IntegrityReport r) {
        return "integrity=" + r.integrityCheck() + ", fk=" + r.foreignKeyViolations().size()
                + ", consistency=" + r.consistencyProblems().size();
    }
}
