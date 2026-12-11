# Changelog

## 1.0.0 — 2026-12-11

First release, implementing SRS 1.0.0.

- Catalog: titles with ISBN-10/13 validation and normalisation, copies, archive, Unicode search with stable 20-row pages.
- Members: register, edit, deactivate, list.
- Loans: borrow, return, renew with the 3-loan limit, 14-day due date, overdue block and one renewal.
- Transactions with `BEGIN IMMEDIATE`, a partial unique index against double loans, append-only audit events.
- Reports: active loans, overdue, member history, inventory summary, with CSV export.
- Backup with `VACUUM INTO`, SHA-256 and a manifest; verified restore into a new file only.
- Interactive CLI with cancel, confirmations, `--verify`, `--backup`, `--verify-backup`, `--restore`, `--init-demo`.
- Security hardening: no default paths or accounts, random identifiers, owner-only files, CSV formula neutralisation, no stack traces by default.
