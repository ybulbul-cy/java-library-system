package com.labnotebook.library.infrastructure.sqlite;

import com.labnotebook.library.application.Page;
import com.labnotebook.library.domain.Member;
import com.labnotebook.library.domain.MemberInput;
import com.labnotebook.library.domain.MemberStatus;
import com.labnotebook.library.domain.NotFoundException;
import com.labnotebook.library.repository.MemberRepository;
import com.labnotebook.library.repository.Tx;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

public final class SqliteMemberRepository implements MemberRepository {
    private static final String COLUMNS =
            "id, member_no, name, contact, status, created_at, updated_at, deactivated_at";

    @Override
    public Member insert(Tx tx, MemberInput in, Instant now) {
        long id = Jdbc.insertReturningId(tx,
                "INSERT INTO members (member_no, name, contact, status, created_at, updated_at) "
                        + "VALUES (?, ?, ?, 'ACTIVE', ?, ?) RETURNING id",
                in.memberNo(), in.name(), in.contact(), Times.format(now), Times.format(now));
        return findById(tx, id).orElseThrow();
    }

    @Override
    public Member updateDetails(Tx tx, long id, String name, String contact, Instant now) {
        int n = Jdbc.update(tx, "UPDATE members SET name = ?, contact = ?, updated_at = ? WHERE id = ?",
                name, contact, Times.format(now), id);
        if (n != 1) {
            throw new NotFoundException("member not found");
        }
        return findById(tx, id).orElseThrow();
    }

    @Override
    public Member deactivate(Tx tx, long id, Instant now) {
        Jdbc.update(tx, "UPDATE members SET status = 'INACTIVE', deactivated_at = ?, updated_at = ? "
                + "WHERE id = ? AND status = 'ACTIVE'", Times.format(now), Times.format(now), id);
        return findById(tx, id).orElseThrow(() -> new NotFoundException("member not found"));
    }

    @Override
    public Optional<Member> findById(Tx tx, long id) {
        return Jdbc.queryOne(tx, "SELECT " + COLUMNS + " FROM members WHERE id = ?", SqliteMemberRepository::map, id);
    }

    @Override
    public Optional<Member> findByNo(Tx tx, String memberNo) {
        return Jdbc.queryOne(tx, "SELECT " + COLUMNS + " FROM members WHERE member_no = ?",
                SqliteMemberRepository::map, memberNo);
    }

    @Override
    public Page<Member> list(Tx tx, boolean includeInactive, int pageIndex, int pageSize) {
        int page = Math.max(0, pageIndex);
        String where = includeInactive ? "" : " WHERE status = 'ACTIVE'";
        long total = Jdbc.queryLong(tx, "SELECT count(*) FROM members" + where);
        List<Member> items = Jdbc.query(tx, "SELECT " + COLUMNS + " FROM members" + where
                        + " ORDER BY name COLLATE NOCASE, id LIMIT ? OFFSET ?",
                SqliteMemberRepository::map, pageSize, (long) page * pageSize);
        return new Page<>(items, page, pageSize, total);
    }

    @Override
    public long count(Tx tx) {
        return Jdbc.queryLong(tx, "SELECT count(*) FROM members");
    }

    private static Member map(ResultSet rs) throws SQLException {
        return new Member(rs.getLong("id"), rs.getString("member_no"), rs.getString("name"), rs.getString("contact"),
                MemberStatus.valueOf(rs.getString("status")), Times.parseInstant(rs.getString("created_at")),
                Times.parseInstant(rs.getString("updated_at")), Times.parseInstant(rs.getString("deactivated_at")));
    }
}
