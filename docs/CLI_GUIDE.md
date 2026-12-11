# CLI guide — LAB NOTEBOOK Library 1.0.0

## Command line

```
Usage: java -jar library.jar --db FILE [options] [action]

Required:
  --db FILE              library database file (created with owner-only permissions if missing)

Options:
  --tz ZONE              time zone for due dates, e.g. Asia/Jerusalem (default: system zone)
  --exports DIR          directory for CSV exports (default: ./exports)
  --verbose              show technical error details
  --fixed-clock INSTANT  run with a frozen clock, e.g. 2026-03-10T07:00:00Z (testing and demos only)

Actions (at most one; without an action the interactive menu starts):
  --init-demo            fill an EMPTY database with synthetic demo data
  --verify               check integrity, foreign keys and loan consistency
  --backup FILE          write a verified, consistent backup (add --overwrite to replace FILE)
  --verify-backup FILE   verify a backup against its .sha256 and .manifest files
  --restore FILE --to NEW  restore a verified backup into a NEW database file (never overwrites)
  --help | --version

Exit status: 0 success, 1 operation failed or check unhealthy, 2 invalid command line.
```

`--db` is required for the menu, `--init-demo`, `--verify` and `--backup`. A wrong
command line prints the usage, exits with `2` and creates no file. `--verify-backup`
and `--restore` work on files only and do not open a live database.

### Examples

```bash
DB=$HOME/lib-data/q4-holdings.db
java -jar library.jar --db "$DB" --tz Asia/Jerusalem              # interactive menu
java -jar library.jar --db "$DB" --verify                         # STATUS: HEALTHY, exit 0
java -jar library.jar --db "$DB" --backup "$HOME/lib-bak/s1.db"   # writes s1.db, s1.db.sha256, s1.db.manifest
java -jar library.jar --verify-backup "$HOME/lib-bak/s1.db"       # RESULT: VALID, exit 0
java -jar library.jar --restore "$HOME/lib-bak/s1.db" --to "$HOME/lib-data/restored-r2.db"
```

## Interactive menu

```
1 Books  2 Copies  3 Members  4 Borrow  5 Return  6 Renew  7 Reports  8 Backup/verify  0 Exit
```

| Menu | Choices |
|---|---|
| 1 Books | 1 Add, 2 Edit, 3 Search, 4 Archive, 5 Show |
| 2 Copies | 1 Add, 2 List, 3 Withdraw |
| 3 Members | 1 Register, 2 Edit, 3 Deactivate, 4 List, 5 Show |
| 4 Borrow | member number, then inventory code, then confirm |
| 5 Return | inventory code, then confirm |
| 6 Renew | loan ID, then confirm |
| 7 Reports | 1 Active loans, 2 Overdue, 3 Member history, 4 Inventory summary |
| 8 Backup/verify | 1 Backup, 2 Verify database, 3 Verify backup file, 4 Restore into new file |

Rules that hold at every prompt:

- Input is one line per answer. Typing `cancel` abandons the current step and
  prints `Cancelled. Nothing was changed.`
- A step that changes data asks for confirmation, for example `Confirm loan (yes/no)`.
  Only `yes` or `y` saves it; `no` or `n` saves nothing.
- An invalid answer is explained and asked again. Business errors are shown as
  `Error: ...` and the menu continues. No stack trace is shown unless `--verbose`.
- When input ends (Ctrl-D), the unfinished step is not saved and the program exits with `0`.
- Text from the database is printed with control and bidirectional-override
  characters removed, so stored data cannot change the terminal.

### Identifiers

When you add a copy or register a member, a random identifier such as
`7QK4-M2XD-9HTA` is offered. Press Enter to keep it, or type your own
(`A-Z`, `0-9`, `-`, 3 to 32 characters). A guessable value, meaning one shorter
than 8 characters, digits only, or made of at most two different characters
(such as `M001`, `12345678`, `ABAB-ABAB`), shows a warning and needs a second
confirmation.
Identifiers cannot be changed after they are saved.

### Search

Search matches title, author, ISBN or an inventory code, ignoring case. Filters:
availability (`any`, `available`, `none`), sort (`title`, `author`, `year`,
`newest`) and whether to include archived titles. Results come 20 per page; type
`n` for the next page and `p` for the previous one. `%` and `_` are searched as
plain characters.

### Reports and CSV

Each report is shown on screen and then asks `Export this report to CSV (yes/no)`. Files go to the
`--exports` directory as `<report>-<UTC timestamp>.csv`:

- UTF-8 with BOM, CRLF line ends, every field quoted.
- Header comment lines give the report name, the UTC generation time, the library
  day, the time zone and the filters.
- Text whose first visible character is `=`, `+`, `-` or `@` (ASCII or full-width), or
  that starts with a tab, carriage return or line feed, is prefixed with `'`.
- Member contact details are never exported.
- The file is written to a temp file and renamed into place, with mode `0600`. An
  existing file is only replaced after you confirm.

### Backup and restore

- **Backup** uses `VACUUM INTO`, so it is consistent while the database is open.
  It then checks the copy with `PRAGMA integrity_check` and writes `<file>.sha256`
  and `<file>.manifest` (checksum, schema version, row counts).
- **Verify backup** recomputes the SHA-256, runs `integrity_check` and
  `foreign_key_check`, and compares the row counts with the manifest.
- **Restore** only writes to a file that does not exist yet, never to the live
  database. It verifies the backup first, copies it, verifies the copy, and leaves
  nothing behind if a check fails. To switch to the restored file, start the
  program with `--db` pointing to it.

## Exit codes

| Code | Meaning |
|---|---|
| 0 | Success, or the check reported HEALTHY / VALID |
| 1 | The operation failed, or the check found a problem |
| 2 | The command line was invalid |
