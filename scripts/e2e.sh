#!/usr/bin/env bash
# End-to-end check of the packaged JAR in a fresh, empty working directory.
# Usage: scripts/e2e.sh [path/to/library.jar]
# Everything it creates is synthetic and lives in a new temporary directory.
set -euo pipefail

JAR="$(cd "$(dirname "${1:-target/library.jar}")" && pwd)/$(basename "${1:-target/library.jar}")"
[ -f "$JAR" ] || { echo "JAR not found: $JAR (run ./mvnw verify first)"; exit 2; }
WORK="$(mktemp -d "${TMPDIR:-/tmp}/lnlib-e2e.XXXXXXXX")"
cd "$WORK"
umask 077
PASS=0
FAIL=0
ok()   { PASS=$((PASS + 1)); echo "PASS  $*"; }
bad()  { FAIL=$((FAIL + 1)); echo "FAIL  $*"; }
check() { local name="$1"; shift; if "$@"; then ok "$name"; else bad "$name"; fi; }
run()  { java -jar "$JAR" "$@"; }

# Random, non-guessable names for every file this run creates.
TAG="$(od -An -N6 -tx1 /dev/urandom | tr -d ' \n')"
DB="data-$TAG/catalog-$TAG.db"
TZ_ID="Asia/Jerusalem"
echo "work dir: $WORK"
echo "java: $(java -version 2>&1 | head -1)"

check "version prints" bash -c "java -jar '$JAR' --version | grep -q '^lab-notebook-library 1.0.0$'"
set +e; run --verify >/dev/null 2>err.txt; st=$?; set -e
check "no --db gives exit 2" test "$st" -eq 2
check "no default database was created" bash -c "! ls *.db data 2>/dev/null | grep -q ."

check "init demo" bash -c "java -jar '$JAR' --db '$DB' --tz $TZ_ID --init-demo | grep -q 'Demo data created'"
check "database file is 0600" test "$(stat -c %a "$DB")" = "600"
check "database dir is 0700" test "$(stat -c %a "$(dirname "$DB")")" = "700"
set +e; run --db "$DB" --init-demo >/dev/null 2>&1; st=$?; set -e
check "second init-demo refused (exit 1)" test "$st" -eq 1
check "verify healthy" bash -c "java -jar '$JAR' --db '$DB' --verify | grep -q 'STATUS: HEALTHY'"

# Interactive session: formula title, copy, member, borrow, CSV export, return.
BOOK_CODE="E2E-$(od -An -N4 -tx1 /dev/urandom | tr -d ' \n' | tr a-f A-F)"
MEMBER_NO="M2E-$(od -An -N4 -tx1 /dev/urandom | tr -d ' \n' | tr a-f A-F)"
printf '%s\n' 1 1 '=HYPERLINK("http://example.invalid","click")' '@Synthetic Author' '' Testing 2024 yes 0 0 \
  | run --db "$DB" --tz $TZ_ID --exports exports > s1.txt
BOOK_ID="$(grep -o 'Saved title ID [0-9]*' s1.txt | grep -o '[0-9]*$')"
check "title saved" test -n "$BOOK_ID"
printf '%s\n' 2 1 "$BOOK_ID" "$BOOK_CODE" yes 0 3 1 "$MEMBER_NO" "Synthetic Operator Test" "" yes 0 \
  4 "$MEMBER_NO" "$BOOK_CODE" yes 7 1 "$MEMBER_NO" no yes 0 0 \
  | run --db "$DB" --tz $TZ_ID --exports exports > s2.txt
check "copy added" grep -q "Added copy $BOOK_CODE" s2.txt
check "member registered" grep -q "Registered member $MEMBER_NO." s2.txt
check "loan created" grep -q "Loan ID [0-9]* created; due" s2.txt
CSV="$(ls exports/active-loans-*.csv | head -1)"
check "csv exported" test -f "$CSV"
check "csv is 0600" test "$(stat -c %a "$CSV")" = "600"
check "csv formula neutralised" grep -q "\"'=HYPERLINK(" "$CSV"
check "csv has no raw formula cell" bash -c "! grep -E '(^|,)\"[[:space:]]*[=+@-]' '$CSV' | grep -v '^#' | grep -q ."
check "csv has no member contact" bash -c "! grep -q '@example' '$CSV'"
printf '%s\n' 5 "$BOOK_CODE" yes 5 "$BOOK_CODE" 0 | run --db "$DB" --tz $TZ_ID > s3.txt
check "return ok" grep -q "Returned loan ID" s3.txt
check "duplicate return refused" grep -q "has no open loan" s3.txt

# cancel leaves no change
before="$(run --db "$DB" --verify | grep '^counts:')"
printf '%s\n' 1 1 "Cancelled Title" cancel 0 3 1 "" cancel 0 0 | run --db "$DB" > s4.txt
after="$(run --db "$DB" --verify | grep '^counts:')"
check "cancel changes nothing" test "$before" = "$after"

# Two separate processes race for one copy: exactly one loan.
RACE_CODE="R4C-$(od -An -N4 -tx1 /dev/urandom | tr -d ' \n' | tr a-f A-F)"
M1="RA1-$(od -An -N4 -tx1 /dev/urandom | tr -d ' \n' | tr a-f A-F)"
M2="RA2-$(od -An -N4 -tx1 /dev/urandom | tr -d ' \n' | tr a-f A-F)"
printf '%s\n' 2 1 "$BOOK_ID" "$RACE_CODE" yes 0 3 1 "$M1" "Racer One" "" yes 1 "$M2" "Racer Two" "" yes 0 0 \
  | run --db "$DB" > s5.txt
for i in 1 2 3; do
  ( printf '%s\n' 4 "$M1" "$RACE_CODE" yes 0 | run --db "$DB" > race1.txt ) &
  ( printf '%s\n' 4 "$M2" "$RACE_CODE" yes 0 | run --db "$DB" > race2.txt ) &
  wait
  wins="$(cat race1.txt race2.txt | grep -c 'created; due' || true)"
  check "process race $i: exactly one loan" test "$wins" -eq 1
  printf '%s\n' 5 "$RACE_CODE" yes 0 | run --db "$DB" > /dev/null
done

# Backup, verify, restore into a new file, verify the restored copy.
BK="vault-$TAG/snap-$TAG.sqlite"
check "backup" bash -c "java -jar '$JAR' --db '$DB' --backup '$BK' | grep -q 'Backup written'"
check "backup is 0600" test "$(stat -c %a "$BK")" = "600"
set +e; run --db "$DB" --backup "$BK" >/dev/null 2>&1; st=$?; set -e
check "backup overwrite needs --overwrite" test "$st" -eq 1
check "verify backup" bash -c "java -jar '$JAR' --verify-backup '$BK' | grep -q 'RESULT: VALID'"
NEWDB="restored-$TAG/catalog.db"
check "restore into new file" bash -c "java -jar '$JAR' --db '$DB' --restore '$BK' --to '$NEWDB' | grep -q 'Restored into new file'"
check "restored db verifies" bash -c "java -jar '$JAR' --db '$NEWDB' --verify | grep -q 'STATUS: HEALTHY'"
check "restored counts equal live" test "$(run --db "$DB" --verify | grep '^counts:')" = "$(run --db "$NEWDB" --verify | grep '^counts:')"
set +e; run --restore "$BK" --to "$NEWDB" >/dev/null 2>&1; st=$?; set -e
check "restore never overwrites" test "$st" -eq 1
cp "$BK" tampered.sqlite; cp "$BK.sha256" tampered.sqlite.sha256; cp "$BK.manifest" tampered.sqlite.manifest
sed -i 's/snap-[0-9a-f]*\.sqlite/tampered.sqlite/' tampered.sqlite.sha256
printf '\x00\x01\x02' | dd of=tampered.sqlite bs=1 seek=40000 conv=notrunc status=none
set +e; run --verify-backup tampered.sqlite > tamper.txt 2>&1; st=$?; set -e
check "tampered backup detected" test "$st" -eq 1

# Foreign file is refused and left unchanged.
printf 'not a library database' > foreign.db
h1="$(sha256sum foreign.db)"
set +e; run --db foreign.db --verify > /dev/null 2> foreign.txt; st=$?; set -e
check "foreign file refused" test "$st" -eq 1
check "foreign file unchanged" test "$h1" = "$(sha256sum foreign.db)"
check "no stack trace for operator" bash -c "! grep -q '	at ' foreign.txt"

echo "----"
echo "e2e: $PASS passed, $FAIL failed (work dir $WORK)"
[ "$FAIL" -eq 0 ]
