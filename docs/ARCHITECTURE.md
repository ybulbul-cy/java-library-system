# Architecture — LAB NOTEBOOK Library 1.0.0

## Layers

```
cli  ──►  application  ──►  repository (interfaces)  ◄──  infrastructure.sqlite / infrastructure.csv
 │             │                                                     │
 └──► config   └──► domain  ◄────────────────────────────────────────┘
```

| Package | Role | May use |
|---|---|---|
| `com.labnotebook.library.domain` | Entities (`Book`, `Copy`, `Member`, `Loan`), enums, value rules (`Isbn`, `Identifiers`, `Text`, `LoanPolicy`) and exceptions (`ValidationException`, `NotFoundException`, `ConflictException`, `StorageException`) | Java SE only, no `java.sql`, no `java.io` |
| `application` | `CatalogService`, `MemberService`, `LoanService`, `ReportService`, `BackupService`, `DemoSeeder`, audit, secure code generator | domain, repository, config |
| `repository` | Repository interfaces, `TransactionManager`, opaque `Tx` | domain |
| `infrastructure.sqlite` | JDBC implementations, migrations, transactions, maintenance (backup, verify) | everything above, `java.sql` |
| `infrastructure.csv` | RFC 4180 CSV writer with formula neutralisation | application |
| `config` | `AppConfig` (database path, time zone, export directory), injectable `AppClock` | Java SE |
| `cli` | Argument parsing, menu, terminal I/O, wiring (`AppContext`) | everything |

`ArchitectureTest` checks these rules on every build. Only `infrastructure.sqlite`
may import `java.sql`.

## Data model (ERD)

```mermaid
erDiagram
    books ||--o{ copies : "has"
    copies ||--o{ loans : "is lent in"
    members ||--o{ loans : "borrows"
    books {
        INTEGER id PK
        TEXT isbn "unique, nullable, 13 digits normalised"
        TEXT title "1..200"
        TEXT author "1..150"
        TEXT category "1..80"
        INTEGER year "nullable, 1..current+1"
        TEXT search_key "case and width folded"
        TEXT created_at
        TEXT updated_at
        TEXT archived_at "nullable"
    }
    copies {
        INTEGER id PK
        INTEGER book_id FK "RESTRICT"
        TEXT inventory_code "unique, [A-Z0-9-] 3..32, immutable"
        TEXT status "AVAILABLE | LOANED | WITHDRAWN"
        TEXT created_at
        TEXT withdrawn_at "set exactly when WITHDRAWN"
    }
    members {
        INTEGER id PK
        TEXT member_no "unique, [A-Z0-9-] 3..32, immutable"
        TEXT name "1..120"
        TEXT contact "nullable, 1..120, never exported"
        TEXT status "ACTIVE | INACTIVE"
        TEXT created_at
        TEXT updated_at
        TEXT deactivated_at
    }
    loans {
        INTEGER id PK
        INTEGER copy_id FK
        INTEGER member_id FK
        TEXT borrowed_at "UTC instant"
        TEXT due_date "local ISO date"
        TEXT returned_at "nullable UTC instant"
        TEXT returned_on "nullable local date"
        INTEGER renewal_count "0..1"
    }
    audit_events {
        INTEGER id PK
        TEXT action
        TEXT entity_type "BOOK | COPY | MEMBER | LOAN | DATABASE"
        INTEGER entity_id
        TEXT occurred_at
        TEXT details "no names, no contact"
    }
    schema_version {
        INTEGER version PK
        TEXT description
        TEXT applied_at
        TEXT checksum "SHA-256 of the migration file"
    }
```

All tables are `STRICT`. Further storage rules:

- `ux_loans_active_copy`: a partial unique index on `loans(copy_id) WHERE returned_at IS NULL`, so a copy can never have two open loans.
- Triggers block `DELETE` on books, copies, members, loans and audit events, block `UPDATE` on audit events, keep `inventory_code`, `member_no` and a loan's copy, member and start time unchangeable, and make `WITHDRAWN` final.
- `PRAGMA application_id = 0x4C4E4C42` ("LNLB") marks the file. A file with any other application id, or with user tables but no library schema, is refused and not modified.

## Classes (OOP)

```mermaid
classDiagram
    class Book { +long id; +String isbn; +String title; +String author; +String category; +Integer year; +Instant archivedAt }
    class Copy { +long id; +long bookId; +String inventoryCode; +CopyStatus status }
    class Member { +long id; +String memberNo; +String name; +String contact; +MemberStatus status }
    class Loan { +long id; +long copyId; +long memberId; +LocalDate dueDate; +Instant returnedAt; +int renewalCount; +isOverdue(today) }
    class LoanPolicy { +dueDate(today); +checkBorrow(); +checkRenew(); +isOverdue() }
    class CatalogService { +addBook(BookInput) Book; +editBook(); +addCopy(bookId, code) Copy; +withdrawCopy(); +archiveBook(); +searchBooks(query, filter, page) Page~BookSummary~ }
    class MemberService { +registerMember(MemberInput) Member; +editMember(); +deactivate(); +listMembers() }
    class LoanService { +borrow(memberNo, inventoryCode) Loan; +returnLoan(inventoryCode) Loan; +renewLoan(loanId) Loan }
    class ReportService { +activeLoans(filter); +getOverdue(asOf); +memberHistory(memberNo); +inventorySummary(); +consistencyProblems() }
    class BackupService { +backup(path, overwrite); +verifyBackup(path); +restore(source, newFile) }
    class TransactionManager { <<interface>> +write(work); +read(work) }
    class BookRepository { <<interface>> }
    class CopyRepository { <<interface>> }
    class MemberRepository { <<interface>> }
    class LoanRepository { <<interface>> }
    class AuditRepository { <<interface>> }
    class DatabaseMaintenance { <<interface>> }
    class SqliteTransactionManager
    class SqliteMaintenance
    class OfflineMaintenance
    Copy --> Book
    Loan --> Copy
    Loan --> Member
    CatalogService --> BookRepository
    CatalogService --> CopyRepository
    LoanService --> LoanRepository
    LoanService --> LoanPolicy
    MemberService --> MemberRepository
    CatalogService --> AuditRepository
    LoanService --> AuditRepository
    MemberService --> AuditRepository
    CatalogService --> TransactionManager
    LoanService --> TransactionManager
    BackupService --> DatabaseMaintenance
    SqliteTransactionManager ..|> TransactionManager
    SqliteMaintenance ..|> DatabaseMaintenance
    OfflineMaintenance ..|> DatabaseMaintenance
```

Entities are immutable Java records. Services validate input with the domain
rules, open one unit of work and pass its `Tx` to every repository call.

## Transactions report

- **One connection per unit of work.** `TransactionManager.write` opens a
  connection, runs `BEGIN IMMEDIATE`, runs the work, and commits. Any exception
  rolls back and closes the connection; nothing is caught and ignored.
  `read` uses `BEGIN DEFERRED`.
- **Every connection** sets `foreign_keys=ON` (and checks it took effect),
  `busy_timeout=5000`, `synchronous=FULL`, `secure_delete=ON` and
  `trusted_schema=OFF`. The database runs in WAL mode.
- **Borrow** reads the member, the copy, the member's open loans and overdue
  state, sets the copy to `LOANED`, inserts the loan and writes the audit event,
  all inside one `BEGIN IMMEDIATE` transaction. Because the write lock is taken
  before the first read, a second borrower waits (up to 5 s) and then sees the
  copy as `LOANED`. The partial unique index is a second, storage-level guard.
- **Return** closes the one open loan, sets the copy back to `AVAILABLE` and
  writes the audit event in one transaction. A second return finds no open loan
  and is refused without changes.
- **Renew** checks the loan is open, not renewed, not past due, and the member
  is active and has no other overdue loan, then adds 14 days to the current due date.
- **Audit events** are written by the same transaction as the change, so a
  rollback removes both.

Evidence: `ConcurrencyTest` (two and eight threads on one copy, same member
racing past the limit, concurrent returns), `RollbackTest` (a fault injected
between the copy update and the loan insert, and after closing a loan; both roll
back everything), and the two-process race in `scripts/e2e.sh`.

## Backup and restore report

| Step | What happens | Check |
|---|---|---|
| Backup | `VACUUM INTO` a temp file in the target directory (consistent while the database is open), switch the copy to `journal_mode=DELETE`, run `integrity_check`, compute SHA-256, rename into place, write `.sha256` and `.manifest` | refuses an existing file unless `--overwrite` |
| Verify backup | recompute SHA-256 against both sidecar files, open read-only, `integrity_check`, `foreign_key_check`, loan consistency, row counts against the manifest | prints `RESULT: VALID` or `RESULT: INVALID` with reasons |
| Restore | verify the backup, copy it to a temp file next to the target, compare SHA-256, open and verify the copy, compare counts, rename to the new name | refuses an existing target and the live database file; leaves nothing behind on failure |

Restore never replaces the live database. The operator starts the program with
`--db` pointing at the restored file. `OfflineMaintenance` lets
`--verify-backup` and `--restore` run without opening any live database.

Measured on the reference load (10k books, 20k copies, 50k loans): backup 186 ms
and verified restore 206 ms (see `docs/TEST_REPORT.md`).

## Design and security decisions

| Decision | Reason |
|---|---|
| `--db` is required; there is no default path | A fixed, well-known file name is easy to guess and easy to overwrite by mistake. |
| Identifiers default to random `XXXX-XXXX-XXXX` (Crockford base32, `SecureRandom`, about 60 bits) | Sequential numbers such as `M001` can be guessed. The SRS format `[A-Z0-9-]`, 3..32, is kept, so manual codes still work, but guessable ones need a second confirmation. |
| Demo data uses random identifiers, synthetic names and no contact details, and only fills an empty database | FR-20 and NFR-08: no real or predictable data. |
| Database file `0600`, new directory `0700`, exports and backups `0600`; a warning when an existing file is readable by others | NFR-08 and SRS §5 "restrictive OS file perms". SQLite's `-wal` and `-shm` files copy the database file's mode (tested). |
| Symbolic-link database paths, directories and paths with SQLite URI characters such as `?` are refused | Prevents writing through a link to another file or switching SQLite into URI or in-memory mode. |
| Migration files carry SHA-256 checksums; a changed migration or a newer schema version stops start-up | NFR-07: migrations are versioned and cannot drift silently. |
| History is append-only through triggers | FR-05, FR-11, FR-17: archive, withdraw and returns never erase history. |
| Member history is ordered newest first | The most recent loans are the ones an operator asks about. |
| `--fixed-clock` freezes the clock | Used by tests, the e2e script and the CSV samples; the operator does not need it. |
| `--init-demo` exits after seeding | Keeps demo creation an explicit, separate step. |
| Terminal output strips control and bidirectional-override characters | Stored text cannot move the cursor, clear the screen or reorder what the operator reads. |
| Errors show no stack trace unless `--verbose` | SRS §5. |
| The database is not encrypted, and there is no login or role model | Out of scope in SRS §1 and §5; documented in README. |
