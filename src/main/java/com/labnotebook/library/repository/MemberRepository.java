package com.labnotebook.library.repository;

import com.labnotebook.library.application.Page;
import com.labnotebook.library.domain.Member;
import com.labnotebook.library.domain.MemberInput;

import java.time.Instant;
import java.util.Optional;

public interface MemberRepository {
    Member insert(Tx tx, MemberInput input, Instant now);

    Member updateDetails(Tx tx, long id, String name, String contact, Instant now);

    Member deactivate(Tx tx, long id, Instant now);

    Optional<Member> findById(Tx tx, long id);

    Optional<Member> findByNo(Tx tx, String memberNo);

    Page<Member> list(Tx tx, boolean includeInactive, int pageIndex, int pageSize);

    long count(Tx tx);
}
