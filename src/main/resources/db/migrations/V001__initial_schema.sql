-- LAB NOTEBOOK Library: initial schema (version 1)
-- All timestamps are ISO-8601 UTC instants; *_date / *_on columns are local ISO dates.

CREATE TABLE books (
    id          INTEGER PRIMARY KEY,
    isbn        TEXT UNIQUE CHECK (isbn IS NULL OR (length(isbn) = 13 AND isbn NOT GLOB '*[^0-9]*')),
    title       TEXT NOT NULL CHECK (length(title) BETWEEN 1 AND 200),
    author      TEXT NOT NULL CHECK (length(author) BETWEEN 1 AND 150),
    category    TEXT NOT NULL CHECK (length(category) BETWEEN 1 AND 80),
    year        INTEGER CHECK (year IS NULL OR year >= 1),
    search_key  TEXT NOT NULL,
    created_at  TEXT NOT NULL,
    updated_at  TEXT NOT NULL,
    archived_at TEXT
) STRICT;

CREATE TABLE copies (
    id             INTEGER PRIMARY KEY,
    book_id        INTEGER NOT NULL REFERENCES books (id) ON DELETE RESTRICT ON UPDATE RESTRICT,
    inventory_code TEXT NOT NULL UNIQUE
                   CHECK (length(inventory_code) BETWEEN 3 AND 32 AND inventory_code NOT GLOB '*[^A-Z0-9-]*'),
    status         TEXT NOT NULL CHECK (status IN ('AVAILABLE', 'LOANED', 'WITHDRAWN')),
    created_at     TEXT NOT NULL,
    withdrawn_at   TEXT,
    CHECK ((status = 'WITHDRAWN') = (withdrawn_at IS NOT NULL))
) STRICT;

CREATE INDEX ix_copies_book ON copies (book_id, status);

CREATE TABLE members (
    id             INTEGER PRIMARY KEY,
    member_no      TEXT NOT NULL UNIQUE
                   CHECK (length(member_no) BETWEEN 3 AND 32 AND member_no NOT GLOB '*[^A-Z0-9-]*'),
    name           TEXT NOT NULL CHECK (length(name) BETWEEN 1 AND 120),
    contact        TEXT CHECK (contact IS NULL OR length(contact) BETWEEN 1 AND 120),
    status         TEXT NOT NULL CHECK (status IN ('ACTIVE', 'INACTIVE')),
    created_at     TEXT NOT NULL,
    updated_at     TEXT NOT NULL,
    deactivated_at TEXT,
    CHECK ((status = 'INACTIVE') = (deactivated_at IS NOT NULL))
) STRICT;

CREATE TABLE loans (
    id            INTEGER PRIMARY KEY,
    copy_id       INTEGER NOT NULL REFERENCES copies (id) ON DELETE RESTRICT ON UPDATE RESTRICT,
    member_id     INTEGER NOT NULL REFERENCES members (id) ON DELETE RESTRICT ON UPDATE RESTRICT,
    borrowed_at   TEXT NOT NULL,
    due_date      TEXT NOT NULL CHECK (due_date GLOB '[0-9][0-9][0-9][0-9]-[0-9][0-9]-[0-9][0-9]'),
    returned_at   TEXT,
    returned_on   TEXT,
    renewal_count INTEGER NOT NULL DEFAULT 0 CHECK (renewal_count IN (0, 1)),
    CHECK ((returned_at IS NULL) = (returned_on IS NULL)),
    CHECK (returned_at IS NULL OR returned_at >= borrowed_at)
) STRICT;

-- At most one open loan per copy: the storage-level guard against double borrowing.
CREATE UNIQUE INDEX ux_loans_active_copy ON loans (copy_id) WHERE returned_at IS NULL;
CREATE INDEX ix_loans_member ON loans (member_id, returned_at);
CREATE INDEX ix_loans_open_due ON loans (due_date) WHERE returned_at IS NULL;

CREATE TABLE audit_events (
    id          INTEGER PRIMARY KEY,
    action      TEXT NOT NULL CHECK (length(action) BETWEEN 1 AND 40),
    entity_type TEXT NOT NULL CHECK (entity_type IN ('BOOK', 'COPY', 'MEMBER', 'LOAN', 'DATABASE')),
    entity_id   INTEGER,
    occurred_at TEXT NOT NULL,
    details     TEXT CHECK (details IS NULL OR length(details) <= 500)
) STRICT;

CREATE INDEX ix_audit_entity ON audit_events (entity_type, entity_id);

-- History is never deleted and identifiers are never rewritten.
CREATE TRIGGER trg_audit_no_update BEFORE UPDATE ON audit_events
BEGIN
    SELECT RAISE(ABORT, 'audit_events is append-only');
END;

CREATE TRIGGER trg_audit_no_delete BEFORE DELETE ON audit_events
BEGIN
    SELECT RAISE(ABORT, 'audit_events is append-only');
END;

CREATE TRIGGER trg_loans_no_delete BEFORE DELETE ON loans
BEGIN
    SELECT RAISE(ABORT, 'loan history cannot be deleted');
END;

CREATE TRIGGER trg_members_no_delete BEFORE DELETE ON members
BEGIN
    SELECT RAISE(ABORT, 'members cannot be deleted; deactivate instead');
END;

CREATE TRIGGER trg_copies_no_delete BEFORE DELETE ON copies
BEGIN
    SELECT RAISE(ABORT, 'copies cannot be deleted; withdraw instead');
END;

CREATE TRIGGER trg_books_no_delete BEFORE DELETE ON books
BEGIN
    SELECT RAISE(ABORT, 'titles cannot be deleted; archive instead');
END;

CREATE TRIGGER trg_copies_code_immutable BEFORE UPDATE OF inventory_code, book_id ON copies
WHEN NEW.inventory_code IS NOT OLD.inventory_code OR NEW.book_id IS NOT OLD.book_id
BEGIN
    SELECT RAISE(ABORT, 'inventory code and title of a copy are immutable');
END;

CREATE TRIGGER trg_members_no_immutable BEFORE UPDATE OF member_no ON members
WHEN NEW.member_no IS NOT OLD.member_no
BEGIN
    SELECT RAISE(ABORT, 'member number is immutable');
END;

CREATE TRIGGER trg_loans_identity_immutable BEFORE UPDATE OF copy_id, member_id, borrowed_at ON loans
WHEN NEW.copy_id IS NOT OLD.copy_id OR NEW.member_id IS NOT OLD.member_id OR NEW.borrowed_at IS NOT OLD.borrowed_at
BEGIN
    SELECT RAISE(ABORT, 'loan identity is immutable');
END;

CREATE TRIGGER trg_copies_withdrawn_final BEFORE UPDATE OF status ON copies
WHEN OLD.status = 'WITHDRAWN' AND NEW.status <> 'WITHDRAWN'
BEGIN
    SELECT RAISE(ABORT, 'a withdrawn copy cannot be reinstated');
END;
