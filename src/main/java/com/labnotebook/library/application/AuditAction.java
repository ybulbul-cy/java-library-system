package com.labnotebook.library.application;

/** Actions recorded in audit_events, in the same transaction as the change. */
public enum AuditAction {
    BOOK_ADDED, BOOK_UPDATED, BOOK_ARCHIVED,
    COPY_ADDED, COPY_WITHDRAWN,
    MEMBER_REGISTERED, MEMBER_UPDATED, MEMBER_DEACTIVATED,
    LOAN_BORROWED, LOAN_RETURNED, LOAN_RENEWED,
    DEMO_SEEDED
}
