package com.labnotebook.library.cli;

import com.labnotebook.library.application.BackupService;
import com.labnotebook.library.application.IntegrityReport;
import com.labnotebook.library.config.AppClock;
import com.labnotebook.library.config.AppConfig;
import com.labnotebook.library.domain.LibraryException;
import com.labnotebook.library.infrastructure.sqlite.OfflineMaintenance;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.TreeMap;

/** Entry point: {@code java -jar library.jar --db FILE [options] [action]}. */
public final class Main {
    public static final String VERSION = "1.0.0";
    static final int OK = 0;
    static final int FAILED = 1;
    static final int USAGE = 2;

    private Main() {
    }

    public static void main(String[] args) {
        PrintStream out = new PrintStream(System.out, true, StandardCharsets.UTF_8);
        PrintStream err = new PrintStream(System.err, true, StandardCharsets.UTF_8);
        System.exit(run(args, System.in, out, err));
    }

    /** Runs the program and returns the exit status; never calls {@code System.exit}. */
    public static int run(String[] args, InputStream in, PrintStream out, PrintStream err) {
        CliArgs cli;
        try {
            cli = CliArgs.parse(args);
        } catch (CliArgs.UsageException e) {
            err.println("Error: " + e.getMessage());
            err.println("Run with --help for usage.");
            return USAGE;
        }
        try {
            return execute(cli, in, out, err);
        } catch (LibraryException e) {
            err.println("Error: " + Terminal.safe(e.getMessage()));
            details(cli, e, err);
            return FAILED;
        } catch (RuntimeException e) {
            err.println("Error: unexpected internal error; the failed step was not saved."
                    + (cli.verbose() ? "" : " Run with --verbose for details."));
            details(cli, e, err);
            return FAILED;
        }
    }

    private static int execute(CliArgs cli, InputStream in, PrintStream out, PrintStream err) {
        switch (cli.action()) {
            case HELP -> {
                out.println(CliArgs.USAGE);
                return OK;
            }
            case VERSION -> {
                out.println("lab-notebook-library " + VERSION);
                return OK;
            }
            default -> {
                // continue below
            }
        }
        AppClock clock = cli.fixedClock() == null ? AppClock.system(cli.zone()) : AppClock.fixed(cli.fixedClock(), cli.zone());
        if (cli.action() == CliArgs.Action.VERIFY_BACKUP || cli.action() == CliArgs.Action.RESTORE) {
            BackupService offline = new BackupService(new OfflineMaintenance(cli.db()), clock);
            if (cli.action() == CliArgs.Action.VERIFY_BACKUP) {
                BackupService.BackupCheck check = offline.verifyBackup(cli.actionPath());
                printCheck(out, check);
                return check.isValid() ? OK : FAILED;
            }
            BackupService.BackupCheck restored = offline.restore(cli.actionPath(), cli.restoreTo());
            out.println("Restored into new file " + restored.file());
            printReport(out, restored.report());
            out.println("The live database was not changed. Point --db at the new file to use it.");
            return OK;
        }
        AppContext app = AppContext.open(new AppConfig(cli.db(), cli.zone(), cli.exports(), clock));
        if (app.database.permissionsTooOpen()) {
            err.println("Warning: the database file can be read or written by other users. Run: chmod 600 "
                    + app.database.file());
        }
        switch (cli.action()) {
            case INIT_DEMO -> {
                var r = app.seeder.seed();
                out.println("Demo data created: " + r.books() + " titles, " + r.copies() + " copies, "
                        + r.members() + " members, " + r.loans() + " loans (all synthetic).");
                return OK;
            }
            case VERIFY -> {
                IntegrityReport report = app.backups.verifyLive();
                printReport(out, report);
                return report.isHealthy() ? OK : FAILED;
            }
            case BACKUP -> {
                var result = app.backups.backup(cli.actionPath(), cli.overwrite());
                out.println("Backup written: " + result.file());
                out.println("sha256: " + result.sha256());
                out.println("Manifest: " + BackupService.manifestOf(result.file()).getFileName()
                        + ", checksum: " + BackupService.checksumOf(result.file()).getFileName());
                out.println("Counts: " + new TreeMap<>(result.counts()));
                return OK;
            }
            default -> {
                Terminal terminal = new Terminal(new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8)), out);
                return new Menu(app, terminal, cli.verbose(), err).run();
            }
        }
    }

    static void printCheck(PrintStream out, BackupService.BackupCheck check) {
        out.println("Backup: " + check.file());
        out.println("checksum: " + (check.checksumMatches() ? "matches" : "DOES NOT MATCH"));
        out.println("manifest counts: " + (check.countsMatch() ? "match" : "DO NOT MATCH"));
        printReport(out, check.report());
        out.println(check.isValid() ? "RESULT: VALID" : "RESULT: INVALID");
    }

    static void printReport(PrintStream out, IntegrityReport r) {
        out.println("integrity_check: " + r.integrityCheck());
        out.println("foreign_key_check: " + (r.foreignKeyViolations().isEmpty() ? "ok" : r.foreignKeyViolations()));
        out.println("consistency: " + (r.consistencyProblems().isEmpty() ? "ok" : ""));
        for (String p : r.consistencyProblems()) {
            out.println("  - " + Terminal.safe(p));
        }
        out.println("schema_version: " + r.schemaVersion());
        Map<String, Long> counts = new TreeMap<>(r.counts());
        out.println("counts: " + counts);
        out.println(r.isHealthy() ? "STATUS: HEALTHY" : "STATUS: PROBLEMS FOUND");
    }

    static void details(CliArgs cli, Throwable e, PrintStream err) {
        if (cli != null && cli.verbose()) {
            e.printStackTrace(err);
        }
    }
}
