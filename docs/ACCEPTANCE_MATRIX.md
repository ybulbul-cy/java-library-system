# Acceptance matrix — LAB NOTEBOOK Library 1.0.0

Status values follow SRS §10: NOT STARTED, IMPLEMENTED, PASS, FAIL, NOT EXECUTED.
"Evidence" points to `docs/TEST_REPORT.md`. Test names are JUnit classes and
methods under `src/test/java/com/labnotebook/library/`; `e2e:` lines are checks
in `scripts/e2e.sh` against the packaged JAR. All runs were on 2026-12-11 from a
clean `git clone` (TEST_REPORT §2–§5).

Abbreviations: `app` = `application`, `sqlite` = `infrastructure/sqlite`.

## Functional requirements

| ID | Requirement | Implementation | Verifying tests | Evidence | Status |
|---|---|---|---|---|---|
| FR-01 | DB init and migrations | `sqlite/Migrator`, `SqliteDatabase`, `db/migrations/V001__initial_schema.sql` | `MigrationTest` (all 7: fresh then reopen, owner-only, foreign file untouched, tampered checksum, newer schema refused, unsafe paths, symlink) | §2, §3 | PASS |
| FR-02 | Add and edit title | `app/CatalogService.addBook/editBook`, `domain/BookInput`, `domain/Isbn` | `CatalogServiceTest.tc02IsbnValidDuplicateAndInvalid`, `.editBookValidatesAndKeepsIsbnUnique`; `BookInputTest` (5); `IsbnTest` (11) | §2 | PASS |
| FR-03 | Manage copies | `CatalogService.addCopy/listCopies/withdrawCopy`, `domain/Identifiers`, `SecureCodeGenerator` | `CatalogServiceTest.tc03TwoCopiesHaveDistinctCodesAndIndependentStatus`; `IdentifiersTest` (14); `SecureCodeGeneratorTest`; `SchemaConstraintTest.uniqueAndChecks`; `CliTest.guessableManualCodesNeedExplicitConfirmation` | §2 | PASS |
| FR-04 | Book search | `CatalogService.searchBooks`, `sqlite/SqliteBookRepository` (allowlisted sort, escaped `LIKE`) | `CatalogServiceTest.fr04SearchUnicodeIsbnCodeAndAvailability`, `.fr04WildcardsInQueryAreLiteral`, `.fr04PaginationIsStableAndComplete`; `TextTest.searchKeyIsCaseAndWidthInsensitive` | §2 | PASS |
| FR-05 | Archive title | `CatalogService.archiveBook` | `CatalogServiceTest.fr05ArchiveBlockedByActiveLoanThenPreservesHistory`; `SchemaConstraintTest.historyCannotBeDeletedOrRewritten` | §2 | PASS |
| FR-06 | Register member | `app/MemberService.registerMember`, `domain/MemberInput` | `MemberServiceTest.fr06RegisterUniqueMemberNumber`, `.generatorCollisionsAreRetriedAndFinallyRefused`; `MemberInputTest` (2) | §2 | PASS |
| FR-07 | Edit and deactivate member | `MemberService.editMember/deactivateMember`, `LoanPolicy` | `MemberServiceTest.fr07EditAndDeactivateBlocksBorrowButAllowsReturn`; `LoanServiceTest.tc05LoanedCopyOrInactiveMemberRejectedWithoutChange` | §2 | PASS |
| FR-08 | Borrow | `app/LoanService.borrow`, `domain/LoanPolicy`, `SqliteTransactionManager` (`BEGIN IMMEDIATE`) | `LoanServiceTest.tc04…`, `.dueDateUsesConfiguredLocalDateNotUtc`, `.tc05…`, `.tc06FourthLoanAndOverdueLoanAreRejected`; `ConcurrencyTest` (all); `RollbackTest.tc13…`; e2e: loan created | §2, §4 | PASS |
| FR-09 | Return | `LoanService.returnLoan` | `LoanServiceTest.tc08ReturnClosesLoanAndDuplicateReturnIsRejected`, `.lateReturnIsRecordedInHistory`, `.returnOfAvailableCopyIsRejected`; `ConcurrencyTest.concurrentReturnsCloseTheLoanOnce`; `RollbackTest.failureDuringReturnRollsBackLoanClose`; e2e: return ok, duplicate return refused | §2, §4 | PASS |
| FR-10 | Renew | `LoanService.renewLoan` | `LoanServiceTest.tc09RenewOnceAddsFourteenDaysToCurrentDueDate`, `.tc09RenewOnDueDateAllowedButAfterDueDateRejected`, `.renewRejectedWhenMemberHasAnotherOverdueLoanOrLoanReturned`; `LoanPolicyTest.renewRules` | §2 | PASS |
| FR-11 | Withdraw copy | `CatalogService.withdrawCopy` | `CatalogServiceTest.tc11WithdrawLoanedCopyIsRejectedAndHistoryKept`; `SchemaConstraintTest.withdrawnCopyCannotBeReinstated` | §2 | PASS |
| FR-12 | Active loans list | `app/ReportService.activeLoans`, `SqliteReportRepository` | `ReportExportTest.allFourReportsExportWithFiltersAndTotals`; `CliTest.fullOperatorJourney` | §2, §4 | PASS |
| FR-13 | Overdue report | `ReportService.getOverdue` with injected `AppClock` | `LoanServiceTest.tc10DueDayIsNotOverdueNextDayIs`; `LoanPolicyTest.overdueAndLateness`; `ReportExportTest.allFourReportsExportWithFiltersAndTotals` | §2 | PASS |
| FR-14 | Member history | `ReportService.memberHistory` | `ReportExportTest.memberHistoryShowsLateFlagAndOrderNewestFirst`, `.tc12…` (no contact column) | §2 | PASS |
| FR-15 | Inventory report | `ReportService.inventorySummary` | `ReportExportTest.allFourReportsExportWithFiltersAndTotals`; `DemoSeederTest.seedsOnlyEmptyDatabaseOnce` | §2 | PASS |
| FR-16 | CSV export | `infrastructure/csv/CsvExporter`, `app/ReportExporter`, `SecureFiles.writeTextAtomically` | `ReportExportTest` (13: formula prefixes, control characters, TC-12, 0600, no contact, overwrite confirm, no temp files left); e2e: csv exported, 0600, neutralised, no raw formula cell, no contact | §2, §4 | PASS |
| FR-17 | Audit | `app/Audit`, `SqliteAuditRepository`, triggers in V001 | `CatalogServiceTest.tc02…`, `.tc03…` (events per entity); `LoanServiceTest` (loan events); `RollbackTest` (audit rolled back with the change); `MemberServiceTest.auditNeverContainsNameOrContact`; `SchemaConstraintTest.historyCannotBeDeletedOrRewritten` | §2 | PASS |
| FR-18 | Backup and restore | `app/BackupService`, `sqlite/SqliteMaintenance`, `sqlite/OfflineMaintenance` | `BackupRestoreTest` (5); `CliTest.fullOperatorJourney`; e2e: backup, 0600, overwrite needs flag, verify backup, restore into new file, restored verifies, counts equal, never overwrites, tampered detected | §2, §4, §6 | PASS |
| FR-19 | CLI | `cli/Main`, `cli/Menu`, `cli/Terminal`, `cli/CliArgs` | `CliTest` (11); e2e: no --db exit 2, no default DB, cancel changes nothing, foreign file refused, no stack trace | §2, §4, §6 | PASS |
| FR-20 | Demo seed | `app/DemoSeeder`, `--init-demo` | `DemoSeederTest` (3); `CliTest.initDemoOnlyOnceAndVerifyReportsHealth`; e2e: init demo, second init refused | §2, §4, §6 | PASS |

## Non-functional requirements

| ID | Requirement | How it is met | Verifying tests | Evidence | Status |
|---|---|---|---|---|---|
| NFR-01 | Data integrity | STRICT tables, FK RESTRICT, UNIQUE, CHECK, partial unique index, triggers; `--verify` runs `integrity_check`, `foreign_key_check` and the LOANED ↔ open-loan consistency query | `SchemaConstraintTest` (5); `BackupRestoreTest.liveVerifyReportsInjectedInconsistency`; `CliTest.unhealthyDatabaseMakesVerifyFail`; e2e: verify healthy | §2, §4, §6 | PASS |
| NFR-02 | Concurrency | `BEGIN IMMEDIATE` per write, busy_timeout 5 s, `ux_loans_active_copy` | `ConcurrencyTest` (8 runs: 5× two threads, 8 threads on two contexts, same member ×6, concurrent returns); e2e: 3 rounds of two JVM processes, exactly one loan each | §2, §4 | PASS |
| NFR-03 | Performance (10k/20k/50k, p95 search ≤ 500 ms on 2 vCPU / 4 GB / SSD) | Indexed search, paged queries | `PerformanceTest.referenceLoadSearchP95AndBackupRestoreTime` (`./mvnw -Pperf test`, pinned to 2 CPUs) | §5: p95 22.949 ms, max 29.461 ms; see the hardware note in §5 | PASS (measured environment differs from the reference in RAM and disk type; stated in §5) |
| NFR-04 | Security | PreparedStatement only, sort allowlist, `LIKE` escape, CSV neutralisation, terminal sanitising, random identifiers | `SqlInjectionTest` (3 incl. static source scan); `ReportExportTest`; `CliTest.terminalSafeStripsControlAndBidiOverrides`; `IdentifiersTest.flagsGuessableValues` | §2, §4 | PASS |
| NFR-05 | Recovery (verified backup and restore to a new DB within 10 min for the reference load) | `VACUUM INTO` + SHA-256 + manifest; restore verifies source and copy | `BackupRestoreTest` (5); `PerformanceTest` (backup + verified restore of the reference load) | §5: backup 163 ms + verified restore 194 ms = 357 ms | PASS |
| NFR-06 | Maintainability (layers, domain without JDBC, ≥80 % line coverage services/domain) | Package rules, JaCoCo gate in `pom.xml` on `domain` and `application` | `ArchitectureTest` (2); `jacoco:check` | §2, §3: domain 100 %, application 90.1 % | PASS |
| NFR-07 | Operation (JAR runs from clean checkout, versioned migrations) | Maven wrapper with pinned checksum, shaded JAR, checksummed migrations | Clean `git clone` → `./mvnw clean verify`; `scripts/e2e.sh` in a fresh temp dir; `MigrationTest.tamperedMigrationChecksumStopsStartup`, `.newerSchemaVersionIsRefused` | §1, §2, §4 | PASS |
| NFR-08 | Privacy (no PII in fixtures or logs; file permissions documented) | Synthetic demo data with no contacts, audit without names or contacts, 0600/0700 files, permissions documented in README and ARCHITECTURE | `MemberServiceTest.auditNeverContainsNameOrContact`; `DemoSeederTest.demoContactsAreClearlySynthetic`; `MigrationTest.newDatabaseFileAndDirectoryAreOwnerOnly`; `FilePermissionTest.walAndShmFilesAreOwnerOnlyWhileAWriteIsOpen`; e2e: file 0600, dir 0700, csv 0600, backup 0600, no contact in CSV | §2, §4 | PASS |

## Test cases (SRS §8)

| TC | Case | Tests | Status |
|---|---|---|---|
| TC-01 | New DB, then reopen | `MigrationTest.freshDatabaseThenReopenKeepsSchemaVersionAndData` | PASS |
| TC-02 | Valid, invalid and duplicate ISBN | `CatalogServiceTest.tc02IsbnValidDuplicateAndInvalid`, `IsbnTest` | PASS |
| TC-03 | Two copies of one title | `CatalogServiceTest.tc03TwoCopiesHaveDistinctCodesAndIndependentStatus` | PASS |
| TC-04 | Active member borrows | `LoanServiceTest.tc04BorrowSetsDueDateStatusAndOneLoan` | PASS |
| TC-05 | Loaned copy or inactive member | `LoanServiceTest.tc05LoanedCopyOrInactiveMemberRejectedWithoutChange` | PASS |
| TC-06 | Fourth loan or existing overdue | `LoanServiceTest.tc06FourthLoanAndOverdueLoanAreRejected` | PASS |
| TC-07 | Two simultaneous borrows | `ConcurrencyTest.tc07TwoSimultaneousBorrowsOfOneCopyExactlyOneSucceeds` (×5), `.tc07EightThreadsOnTwoIndependentConnectionsStillOneLoan`; e2e process race ×3 | PASS |
| TC-08 | Return and duplicate return | `LoanServiceTest.tc08ReturnClosesLoanAndDuplicateReturnIsRejected` | PASS |
| TC-09 | Renew twice and after due | `LoanServiceTest.tc09RenewOnceAddsFourteenDaysToCurrentDueDate`, `.tc09RenewOnDueDateAllowedButAfterDueDateRejected` | PASS |
| TC-10 | Clock on due day and next day | `LoanServiceTest.tc10DueDayIsNotOverdueNextDayIs` | PASS |
| TC-11 | Withdraw a loaned copy | `CatalogServiceTest.tc11WithdrawLoanedCopyIsRejectedAndHistoryKept` | PASS |
| TC-12 | CSV text starting with `=` or `+` | `ReportExportTest.tc12FormulaTitleAndNameAreNeutralizedInExportedCsv`, `.neutralizesFormulaPrefixes`; e2e csv checks | PASS |
| TC-13 | Failure after update, before insert | `RollbackTest.tc13FailureBetweenStatusUpdateAndInsertRollsBackEverything` | PASS |
| TC-14 | Backup and restore | `BackupRestoreTest.tc14BackupVerifyRestoreRoundTripWhileDatabaseIsOpen`; e2e backup/restore checks | PASS |
| TC-15 | CLI journey and performance | `CliTest.fullOperatorJourney`; `scripts/e2e.sh` (35/35); `PerformanceTest` | PASS |

## Completion

FR + NFR that passed every acceptance test: **28 of 28 = 100 %** (SRS §10 formula).

Delivery gates (SRS §10):

| Gate | Result |
|---|---|
| Runs from a clean environment as README says | Met: fresh `git clone`, `./mvnw clean verify`, e2e in a new temp dir (TEST_REPORT §1–§4), and a rebuild from the release zip (§7) |
| Functional, negative and security tests pass | Met: 126 JUnit tests, 0 failures; e2e 35/35 |
| Real usage output checked | Met: TEST_REPORT §6 and `samples/` |
| No known blocking defect | Met: none open |
| Documentation complete | Met: README, SRS, ARCHITECTURE, CLI_GUIDE, TEST_REPORT, ACCEPTANCE_MATRIX, CHANGELOG |
| Rebuildable source archive | Met: `java-library-1.0.0-src.zip` with `SHA256SUMS`, unpacked and rebuilt from scratch (TEST_REPORT §7, `RELEASE_CHECK.txt`) |

Known limits that do not fail any requirement are listed in TEST_REPORT §8.
