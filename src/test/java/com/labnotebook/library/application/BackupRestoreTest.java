package com.labnotebook.library.application;

import com.labnotebook.library.cli.AppContext;
import com.labnotebook.library.config.AppConfig;
import com.labnotebook.library.domain.ConflictException;
import com.labnotebook.library.domain.StorageException;
import com.labnotebook.library.domain.ValidationException;
import com.labnotebook.library.support.TestLibrary;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.RandomAccessFile;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** FR-18, TC-14, NFR-01. */
class BackupRestoreTest {
    @TempDir
    Path dir;

    private static String perms(Path p) throws Exception {
        return PosixFilePermissions.toString(Files.getPosixFilePermissions(p));
    }

    @Test
    void tc14BackupVerifyRestoreRoundTripWhileDatabaseIsOpen() throws Exception {
        TestLibrary lib = TestLibrary.create(dir.resolve("live"));
        lib.app.seeder.seed();
        Map<String, Long> liveCounts = lib.app.backups.verifyLive().counts();
        Path target = dir.resolve("safe").resolve("snap-q7.sqlite");

        var result = lib.app.backups.backup(target, false);
        assertEquals(target, result.file());
        assertEquals(liveCounts, result.counts());
        assertEquals("rw-------", perms(target));
        assertEquals("rw-------", perms(BackupService.manifestOf(target)));
        assertTrue(Files.readString(BackupService.checksumOf(target)).startsWith(result.sha256()));
        String manifest = Files.readString(BackupService.manifestOf(target), StandardCharsets.UTF_8);
        assertTrue(manifest.contains("format=lab-notebook-library-backup/1"));
        assertTrue(manifest.contains("count.loans=" + liveCounts.get("loans")));
        assertFalse(Files.exists(Path.of(target + "-wal")), "backup is a single self-contained file");

        var check = lib.app.backups.verifyBackup(target);
        assertTrue(check.isValid(), check.toString());
        assertEquals("ok", check.report().integrityCheck());

        Path restored = dir.resolve("restored").resolve("revived-x3.sqlite");
        var restore = lib.app.backups.restore(target, restored);
        assertTrue(restore.isValid());
        assertEquals("rw-------", perms(restored));
        // the restored file opens as a normal library with the same data
        AppContext reopened = AppContext.open(new AppConfig(restored, TestLibrary.ZONE, dir.resolve("e"),
                lib.app.config.clock()));
        assertEquals(liveCounts, reopened.backups.verifyLive().counts());
        assertEquals(lib.app.reports.activeLoans(LoanFilter.all()), reopened.reports.activeLoans(LoanFilter.all()));
        assertTrue(reopened.backups.verifyLive().isHealthy());
    }

    @Test
    void restoreRefusesExistingTargetAndNeverTouchesLive() throws Exception {
        TestLibrary lib = TestLibrary.create(dir.resolve("live"));
        lib.book("Something");
        Path target = dir.resolve("b.sqlite");
        lib.app.backups.backup(target, false);
        Path existing = dir.resolve("existing.sqlite");
        Files.writeString(existing, "keep me");
        assertThrows(ConflictException.class, () -> lib.app.backups.restore(target, existing));
        assertEquals("keep me", Files.readString(existing));
        assertThrows(ConflictException.class, () -> lib.app.backups.restore(target, lib.dbFile));
        assertThrows(ConflictException.class, () -> lib.app.backups.backup(target, false), "no silent overwrite");
        lib.book("Another");
        var second = lib.app.backups.backup(target, true);
        assertEquals(2L, second.counts().get("books"));
        assertThrows(ValidationException.class, () -> lib.app.backups.backup(lib.dbFile, true));
        assertThrows(ValidationException.class, () -> lib.app.backups.backup(Path.of(lib.dbFile + "-wal"), true));
        assertThrows(ValidationException.class, () -> lib.app.backups.backup(dir, true));
    }

    @Test
    void tamperedBackupIsDetectedAndNotRestored() throws Exception {
        TestLibrary lib = TestLibrary.create(dir.resolve("live"));
        lib.app.seeder.seed();
        Path target = dir.resolve("tamper.sqlite");
        lib.app.backups.backup(target, false);
        try (RandomAccessFile raf = new RandomAccessFile(target.toFile(), "rw")) {
            raf.seek(raf.length() / 2);
            int b = raf.read();
            raf.seek(raf.length() / 2);
            raf.write(b ^ 0xFF);
        }
        var check = lib.app.backups.verifyBackup(target);
        assertFalse(check.checksumMatches());
        assertFalse(check.isValid());
        Path dest = dir.resolve("never.sqlite");
        assertThrows(StorageException.class, () -> lib.app.backups.restore(target, dest));
        assertFalse(Files.exists(dest));
        try (var s = Files.list(dir)) {
            assertTrue(s.noneMatch(p -> p.getFileName().toString().contains(".tmp")), "no temp files left");
        }
    }

    @Test
    void manifestCountMismatchIsDetected() throws Exception {
        TestLibrary lib = TestLibrary.create(dir.resolve("live"));
        lib.book("Counted");
        Path target = dir.resolve("counts.sqlite");
        lib.app.backups.backup(target, false);
        Path manifest = BackupService.manifestOf(target);
        Files.writeString(manifest, Files.readString(manifest).replace("count.books=1", "count.books=7"));
        assertFalse(lib.app.backups.verifyBackup(target).countsMatch());
        assertThrows(StorageException.class, () -> lib.app.backups.restore(target, dir.resolve("n.sqlite")));
    }

    @Test
    void liveVerifyReportsInjectedInconsistency() throws Exception {
        TestLibrary lib = TestLibrary.create(dir);
        var c = lib.copy(lib.book("Broken State"));
        try (var conn = lib.rawConnection(); var st = conn.createStatement()) {
            st.executeUpdate("UPDATE copies SET status='LOANED' WHERE id=" + c.id());
        }
        IntegrityReport report = lib.app.backups.verifyLive();
        assertEquals("ok", report.integrityCheck());
        assertFalse(report.isHealthy());
        assertEquals(1, report.consistencyProblems().size());
    }
}
