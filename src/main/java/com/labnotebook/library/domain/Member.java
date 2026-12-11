package com.labnotebook.library.domain;

import java.time.Instant;

/** A library member record (not a login account). Immutable. */
public record Member(long id, String memberNo, String name, String contact, MemberStatus status,
                     Instant createdAt, Instant updatedAt, Instant deactivatedAt) {
    public boolean isActive() {
        return status == MemberStatus.ACTIVE;
    }
}
