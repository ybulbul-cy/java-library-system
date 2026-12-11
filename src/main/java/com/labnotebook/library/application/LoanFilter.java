package com.labnotebook.library.application;

/** Filter for the active-loans report. Null member number means all members. */
public record LoanFilter(String memberNo, boolean overdueOnly) {
    public static LoanFilter all() {
        return new LoanFilter(null, false);
    }
}
