package com.labnotebook.library.cli;

import java.nio.file.Path;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.List;

/** Parsed command line. Parsing never touches the file system. */
record CliArgs(Path db, ZoneId zone, Path exports, Action action, Path actionPath, Path restoreTo,
               boolean overwrite, Instant fixedClock, boolean verbose) {

    enum Action { MENU, HELP, VERSION, INIT_DEMO, VERIFY, BACKUP, VERIFY_BACKUP, RESTORE }

    /** Bad command line; the CLI prints the message and exits with status 2. */
    static final class UsageException extends RuntimeException {
        private static final long serialVersionUID = 1L;

        UsageException(String message) {
            super(message);
        }
    }

    static final String USAGE = String.join("\n",
            "Usage: java -jar library.jar --db FILE [options] [action]",
            "",
            "Required:",
            "  --db FILE              library database file (created with owner-only permissions if missing)",
            "",
            "Options:",
            "  --tz ZONE              time zone for due dates, e.g. Asia/Jerusalem (default: system zone)",
            "  --exports DIR          directory for CSV exports (default: ./exports)",
            "  --verbose              show technical error details",
            "  --fixed-clock INSTANT  run with a frozen clock, e.g. 2026-03-10T07:00:00Z (testing and demos only)",
            "",
            "Actions (at most one; without an action the interactive menu starts):",
            "  --init-demo            fill an EMPTY database with synthetic demo data",
            "  --verify               check integrity, foreign keys and loan consistency",
            "  --backup FILE          write a verified, consistent backup (add --overwrite to replace FILE)",
            "  --verify-backup FILE   verify a backup against its .sha256 and .manifest files",
            "  --restore FILE --to NEW  restore a verified backup into a NEW database file (never overwrites)",
            "  --help | --version",
            "",
            "Exit status: 0 success, 1 operation failed or check unhealthy, 2 invalid command line.");

    static CliArgs parse(String[] argv) {
        Path db = null;
        Path exports = null;
        Path actionPath = null;
        Path restoreTo = null;
        ZoneId zone = null;
        Instant fixed = null;
        boolean overwrite = false;
        boolean verbose = false;
        List<Action> actions = new ArrayList<>();
        for (int i = 0; i < argv.length; i++) {
            String a = argv[i];
            switch (a) {
                case "--db" -> db = path(a, value(argv, ++i, a));
                case "--tz" -> zone = zone(value(argv, ++i, a));
                case "--exports" -> exports = path(a, value(argv, ++i, a));
                case "--fixed-clock" -> fixed = instant(value(argv, ++i, a));
                case "--overwrite" -> overwrite = true;
                case "--verbose" -> verbose = true;
                case "--help", "-h" -> actions.add(Action.HELP);
                case "--version" -> actions.add(Action.VERSION);
                case "--init-demo" -> actions.add(Action.INIT_DEMO);
                case "--verify" -> actions.add(Action.VERIFY);
                case "--backup" -> {
                    actions.add(Action.BACKUP);
                    actionPath = path(a, value(argv, ++i, a));
                }
                case "--verify-backup" -> {
                    actions.add(Action.VERIFY_BACKUP);
                    actionPath = path(a, value(argv, ++i, a));
                }
                case "--restore" -> {
                    actions.add(Action.RESTORE);
                    actionPath = path(a, value(argv, ++i, a));
                }
                case "--to" -> restoreTo = path(a, value(argv, ++i, a));
                default -> throw new UsageException("unknown argument: " + Terminal.safe(a));
            }
        }
        if (actions.size() > 1) {
            throw new UsageException("choose only one action");
        }
        Action action = actions.isEmpty() ? Action.MENU : actions.get(0);
        if (action == Action.HELP || action == Action.VERSION) {
            return new CliArgs(db, zone, exports, action, null, null, false, fixed, verbose);
        }
        if (action == Action.RESTORE && restoreTo == null) {
            throw new UsageException("--restore needs --to NEW_FILE");
        }
        if (restoreTo != null && action != Action.RESTORE) {
            throw new UsageException("--to is only used with --restore");
        }
        if (overwrite && action != Action.BACKUP) {
            throw new UsageException("--overwrite is only used with --backup");
        }
        boolean needsDb = action != Action.VERIFY_BACKUP && action != Action.RESTORE;
        if (needsDb && db == null) {
            throw new UsageException("--db FILE is required (there is no default database location)");
        }
        return new CliArgs(db, zone == null ? ZoneId.systemDefault() : zone,
                exports == null ? Path.of("exports") : exports, action, actionPath, restoreTo, overwrite, fixed, verbose);
    }

    private static String value(String[] argv, int i, String option) {
        if (i >= argv.length || argv[i].startsWith("--")) {
            throw new UsageException(option + " needs a value");
        }
        return argv[i];
    }

    private static Path path(String option, String raw) {
        if (raw.isBlank()) {
            throw new UsageException(option + " needs a non-empty path");
        }
        try {
            return Path.of(raw);
        } catch (RuntimeException e) {
            throw new UsageException(option + ": invalid path");
        }
    }

    private static ZoneId zone(String raw) {
        try {
            return ZoneId.of(raw);
        } catch (RuntimeException e) {
            throw new UsageException("--tz: unknown time zone " + Terminal.safe(raw));
        }
    }

    private static Instant instant(String raw) {
        try {
            return Instant.parse(raw);
        } catch (DateTimeParseException e) {
            throw new UsageException("--fixed-clock: expected an ISO instant such as 2026-03-10T07:00:00Z");
        }
    }
}
