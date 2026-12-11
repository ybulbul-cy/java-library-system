package com.labnotebook.library.application;

import java.util.List;

/** A member's full loan history (returns and renewals included), without contact data. */
public record MemberHistory(String memberNo, String memberName, String status, List<LoanSummary> loans) {
    public MemberHistory {
        loans = List.copyOf(loans);
    }
}
