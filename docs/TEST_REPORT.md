# Test report — LAB NOTEBOOK Library 1.0.0

Every result below was produced by running the command shown, on 2026-12-11, in
the environment in §1. Nothing was copied from an earlier run unless it says so.
Output is trimmed only where marked; the environment prints a harmless
`Picked up JAVA_TOOL_OPTIONS` line on every JVM start, which was filtered out.

## 1. Environment

| Item | Value |
|---|---|
| Source | fresh `git clone` of commit `91025c7` into an empty temp directory |
| JDK | OpenJDK 21.0.13.1 (Ubuntu build), `/usr/lib/jvm/java-21-openjdk-amd64` |
| Maven | 3.9.11 through `./mvnw` (wrapper 3.3.4, distribution SHA-256 pinned) |
| OS | Linux 6.18.44, amd64, UTF-8 locale |
| CPU | 4 vCPU Intel Xeon @ 2.10 GHz (cloud VM); the performance test was pinned to 2 CPUs with `taskset -c 0,1` |
| RAM | 16 GiB in the VM; the performance JVM was limited to `-Xmx1g` and reported 2 available processors |
| Disk | virtual disk `vda`, 256 GB; the kernel reports it as rotational (`ROTA=1`), so the SSD condition of NFR-03 could not be confirmed |

```
$ ./mvnw -v
Apache Maven 3.9.11 (3e54c93a704957b63ee3494413a2b544fd3d825b)
Java version: 21.0.13.1, vendor: Ubuntu, runtime: /usr/lib/jvm/java-21-openjdk-amd64
Default locale: en_US, platform encoding: UTF-8
OS name: "linux", version: "6.18.44-fc-v1523", arch: "amd64", family: "unix"
```

## 2. Build and tests: `./mvnw -B clean verify`

Exit code 0. Compiler flags `-Xlint:all -Werror`. Gate lines:

```
[INFO] Rule 0: org.apache.maven.enforcer.rules.version.RequireJavaVersion passed
[INFO] Rule 1: org.apache.maven.enforcer.rules.version.RequireMavenVersion passed
[INFO] Rule 2: org.apache.maven.enforcer.rules.RequirePluginVersions passed
[INFO] Rule 3: org.apache.maven.enforcer.rules.dependency.DependencyConvergence passed
[INFO] Compiling 71 source files with javac [debug release 21] to target/classes
[INFO] Compiling 24 source files with javac [debug release 21] to target/test-classes
[INFO] All coverage checks have been met.
[INFO] BUILD SUCCESS
[INFO] Total time:  8.837 s
```

Per test class:

```
[INFO] Tests run: 1, Failures: 0, Errors: 0, Skipped: 0, Time elapsed: 0.368 s -- in com.labnotebook.library.infrastructure.FilePermissionTest
[INFO] Tests run: 7, Failures: 0, Errors: 0, Skipped: 0, Time elapsed: 0.125 s -- in com.labnotebook.library.infrastructure.MigrationTest
[INFO] Tests run: 5, Failures: 0, Errors: 0, Skipped: 0, Time elapsed: 0.177 s -- in com.labnotebook.library.infrastructure.SchemaConstraintTest
[INFO] Tests run: 11, Failures: 0, Errors: 0, Skipped: 0, Time elapsed: 0.306 s -- in com.labnotebook.library.cli.CliTest
[INFO] Tests run: 13, Failures: 0, Errors: 0, Skipped: 0, Time elapsed: 0.236 s -- in com.labnotebook.library.application.ReportExportTest
[INFO] Tests run: 8, Failures: 0, Errors: 0, Skipped: 0, Time elapsed: 0.349 s -- in com.labnotebook.library.application.CatalogServiceTest
[INFO] Tests run: 8, Failures: 0, Errors: 0, Skipped: 0, Time elapsed: 0.349 s -- in com.labnotebook.library.application.ConcurrencyTest
[INFO] Tests run: 2, Failures: 0, Errors: 0, Skipped: 0, Time elapsed: 0.044 s -- in com.labnotebook.library.application.RollbackTest
[INFO] Tests run: 1, Failures: 0, Errors: 0, Skipped: 0, Time elapsed: 0.182 s -- in com.labnotebook.library.application.SecureCodeGeneratorTest
[INFO] Tests run: 3, Failures: 0, Errors: 0, Skipped: 0, Time elapsed: 0.064 s -- in com.labnotebook.library.application.SqlInjectionTest
[INFO] Tests run: 11, Failures: 0, Errors: 0, Skipped: 0, Time elapsed: 0.284 s -- in com.labnotebook.library.application.LoanServiceTest
[INFO] Tests run: 5, Failures: 0, Errors: 0, Skipped: 0, Time elapsed: 0.157 s -- in com.labnotebook.library.application.MemberServiceTest
[INFO] Tests run: 3, Failures: 0, Errors: 0, Skipped: 0, Time elapsed: 0.072 s -- in com.labnotebook.library.application.DemoSeederTest
[INFO] Tests run: 5, Failures: 0, Errors: 0, Skipped: 0, Time elapsed: 0.122 s -- in com.labnotebook.library.application.BackupRestoreTest
[INFO] Tests run: 2, Failures: 0, Errors: 0, Skipped: 0, Time elapsed: 0.013 s -- in com.labnotebook.library.architecture.ArchitectureTest
[INFO] Tests run: 4, Failures: 0, Errors: 0, Skipped: 0, Time elapsed: 0.005 s -- in com.labnotebook.library.domain.LoanPolicyTest
[INFO] Tests run: 2, Failures: 0, Errors: 0, Skipped: 0, Time elapsed: 0.002 s -- in com.labnotebook.library.domain.MemberInputTest
[INFO] Tests run: 14, Failures: 0, Errors: 0, Skipped: 0, Time elapsed: 0.025 s -- in com.labnotebook.library.domain.IdentifiersTest
[INFO] Tests run: 11, Failures: 0, Errors: 0, Skipped: 0, Time elapsed: 0.023 s -- in com.labnotebook.library.domain.IsbnTest
[INFO] Tests run: 5, Failures: 0, Errors: 0, Skipped: 0, Time elapsed: 0.006 s -- in com.labnotebook.library.domain.BookInputTest
[INFO] Tests run: 5, Failures: 0, Errors: 0, Skipped: 0, Time elapsed: 0.006 s -- in com.labnotebook.library.domain.TextTest
[INFO] Tests run: 126, Failures: 0, Errors: 0, Skipped: 0
```

The `perf`-tagged test is excluded from the default build and run in §5.
Built artifact: `target/library.jar`, 12,561,741 bytes,
SHA-256 `549a55b80288bf41286754a6dc158cf3d11eafc654b805b41d5edee1c669d591`
(the JAR is rebuilt by `./mvnw verify`; its bytes can differ between builds).

## 3. Coverage (JaCoCo, from the same run)

The build fails if line coverage of `domain` or `application` is under 80 % (NFR-06).

| Package | Lines covered | Line % | Branch % |
|---|---|---|---|
| domain | 137/137 | 100.0 % | 97.1 % |
| application | 548/608 | 90.1 % | 78.1 % |
| config | 14/15 | 93.3 % | 50.0 % |
| infrastructure.csv | 41/42 | 97.6 % | 86.4 % |
| infrastructure.sqlite | 414/494 | 83.8 % | 64.3 % |
| cli | 450/648 | 69.4 % | 59.8 % |
| repository | 1/1 | 100.0 % | — |
| **all** | 1605/1945 | 82.5 % | 70.5 % |

`cli` is below 80 %. NFR-06 sets the bar for services and domain only; the CLI is
also exercised end to end in §4.

## 4. Packaged JAR from a clean directory: `bash scripts/e2e.sh target/library.jar`

The script creates a new temp directory with `umask 077`, random file names, and
drives the JAR as a separate process. Exit code 0.

```
work dir: <tmp>
PASS  version prints
PASS  no --db gives exit 2
PASS  no default database was created
PASS  init demo
PASS  database file is 0600
PASS  database dir is 0700
PASS  second init-demo refused (exit 1)
PASS  verify healthy
PASS  title saved
PASS  copy added
PASS  member registered
PASS  loan created
PASS  csv exported
PASS  csv is 0600
PASS  csv formula neutralised
PASS  csv has no raw formula cell
PASS  csv has no member contact
PASS  return ok
PASS  duplicate return refused
PASS  cancel changes nothing
http.auth.tunneling.disabledSchemes= -Djdk.http.auth.proxying.disabledSchemes=
PASS  process race 1: exactly one loan
PASS  process race 2: exactly one loan
PASS  process race 3: exactly one loan
PASS  backup
PASS  backup is 0600
PASS  backup overwrite needs --overwrite
PASS  verify backup
PASS  restore into new file
PASS  restored db verifies
PASS  restored counts equal live
PASS  restore never overwrites
PASS  tampered backup detected
PASS  foreign file refused
PASS  foreign file unchanged
PASS  no stack trace for operator
----
e2e: 35 passed, 0 failed (work dir <tmp>)
```

The "process race" checks start two JVMs that borrow the same copy at almost the
same moment. JVM start-up time makes the overlap approximate; the exact,
latch-synchronised race is `ConcurrencyTest` in §2.

## 5. Performance (NFR-03, NFR-05): `taskset -c 0,1 ./mvnw -B -Pperf test`

Exit code 0. The test loads the reference data set through the repositories,
runs 20 warm-up and then 560 measured searches (title, author, ISBN and code
queries, availability filters and sort orders, each on page 1 and page 3), then a backup and a verified
restore of the whole database.

```
[INFO] Tests run: 1, Failures: 0, Errors: 0, Skipped: 0, Time elapsed: 13.96 s -- in com.labnotebook.library.perf.PerformanceTest
[INFO] Tests run: 1, Failures: 0, Errors: 0, Skipped: 0
[INFO] BUILD SUCCESS
[INFO] Total time:  16.187 s
$ cat target/perf-results.txt
reference load: books=10000 copies=20000 loans=50000 members=5000 (generated in 3962 ms)
database file bytes=11665408
search samples=560 p50_ms=18.125 p95_ms=22.949 max_ms=29.461 limit_p95_ms=500
backup_ms=163 restore_verified_ms=194 total_ms=357 limit_ms=600000
jvm availableProcessors=2 maxHeapMiB=1024 peakRss=236304 kB
java=21.0.13.1 os=Linux amd64
```

| Criterion | Limit | Measured | Result |
|---|---|---|---|
| p95 search time | ≤ 500 ms | 22.949 ms | PASS |
| Backup + verified restore of the reference load | ≤ 10 min | 357 ms | PASS |

**Hardware note.** The SRS reference is 2 vCPU, 4 GB RAM and an SSD. This run
used 2 pinned vCPUs and a 1 GiB heap (peak resident memory 236 MB), but the VM
has 16 GiB of RAM, so the OS file cache was larger than on the reference machine,
and the disk type could not be confirmed. The database file is 11.7 MB, so it
would also fit in the page cache of a 4 GB machine. The measured p95 is about
22 times under the limit. An earlier run on the same machine gave p95 24.297 ms.

## 6. Real usage output (packaged JAR, synthetic data)

Temp paths are shown as `<tmp>`.

```
$ java -jar library.jar --version
lab-notebook-library 1.0.0
[exit 0]
$ java -jar library.jar --verify
Error: --db FILE is required (there is no default database location)
Run with --help for usage.
[exit 2]
$ java -jar library.jar --db <tmp>/v3/hx-41.db --init-demo --tz Asia/Jerusalem
Demo data created: 12 titles, 16 copies, 6 members, 5 loans (all synthetic).
[exit 0]
$ java -jar library.jar --db <tmp>/v3/hx-41.db --verify
integrity_check: ok
foreign_key_check: ok
consistency: ok
schema_version: 1
counts: {audit_events=43, books=12, copies=16, loans=5, members=6, schema_version=1}
STATUS: HEALTHY
[exit 0]
$ java -jar library.jar --db <tmp>/v3/hx-41.db --backup <tmp>/bk/s1.db
Backup written: <tmp>/bk/s1.db
sha256: 36e7960bfc06d284d8513792b122e0118b2c3b6b2291323c70862afa9b6ae136
Manifest: s1.db.manifest, checksum: s1.db.sha256
Counts: {audit_events=43, books=12, copies=16, loans=5, members=6, schema_version=1}
[exit 0]
$ java -jar library.jar --verify-backup <tmp>/bk/s1.db
Backup: <tmp>/bk/s1.db
checksum: matches
manifest counts: match
integrity_check: ok
foreign_key_check: ok
consistency: ok
schema_version: 1
counts: {audit_events=43, books=12, copies=16, loans=5, members=6, schema_version=1}
STATUS: HEALTHY
RESULT: VALID
[exit 0]
$ java -jar library.jar --restore <tmp>/bk/s1.db --to <tmp>/v3/r2.db
Restored into new file <tmp>/v3/r2.db
integrity_check: ok
foreign_key_check: ok
consistency: ok
schema_version: 1
counts: {audit_events=43, books=12, copies=16, loans=5, members=6, schema_version=1}
STATUS: HEALTHY
The live database was not changed. Point --db at the new file to use it.
[exit 0]
$ java -jar library.jar --restore <tmp>/bk/s1.db --to <tmp>/v3/r2.db
Error: restore target already exists; restore only into a new file
[exit 1]
<tmp>/bk:
total 76
-rw------- 1 root root 69632 Dec 11 09:03 s1.db
-rw------- 1 root root   286 Dec 11 09:03 s1.db.manifest
-rw------- 1 root root    72 Dec 11 09:03 s1.db.sha256

<tmp>/v3:
total 136
-rw------- 1 root root 69632 Dec 11 09:03 hx-41.db
-rw------- 1 root root 69632 Dec 11 09:03 r2.db
```

CSV samples generated with `--fixed-clock 2026-12-11T09:00:00Z --tz Asia/Jerusalem`
from a demo database are in `samples/`.

## 7. Release archive check

The release zip `java-library-1.0.0-src.zip` is built from the `v1.0.0` tag with
`git archive` (no `target/`, no database files). It was unpacked into an empty
directory and rebuilt with `./mvnw -B clean verify`. That output, and the
`SHA256SUMS` of the zip and the JAR built from it, are in `RELEASE_CHECK.txt`
next to the zip, because they are produced after this file is frozen in the tag.

## 8. Known limits (no requirement fails because of them)

- Tested on Linux only. File-permission hardening needs a POSIX file system;
  `mvnw.cmd` is included but Windows was not run.
- The database is not encrypted (SRS §5). Use an encrypted disk for real data.
- Single operator, no login or roles (SRS §1).
- NFR-03 was measured on the hardware in §1, not on a 4 GB / SSD machine.
- `cli` line coverage is 69.4 %; the CLI is covered by `CliTest` and §4.

## 9. Not executed

None. Every mandatory test in SRS §6–§8 was run and passed.
