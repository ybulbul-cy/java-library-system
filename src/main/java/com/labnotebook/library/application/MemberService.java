package com.labnotebook.library.application;

import com.labnotebook.library.config.AppClock;
import com.labnotebook.library.domain.ConflictException;
import com.labnotebook.library.domain.Identifiers;
import com.labnotebook.library.domain.Member;
import com.labnotebook.library.domain.MemberInput;
import com.labnotebook.library.domain.NotFoundException;
import com.labnotebook.library.domain.Text;
import com.labnotebook.library.repository.AuditRepository;
import com.labnotebook.library.repository.MemberRepository;
import com.labnotebook.library.repository.TransactionManager;
import com.labnotebook.library.repository.Tx;

import java.time.Instant;

/** Member records (FR-06, FR-07). Contact data never enters audit details. */
public final class MemberService {
    public static final int PAGE_SIZE = 20;

    private final TransactionManager tm;
    private final MemberRepository members;
    private final Audit audit;
    private final AppClock clock;

    public MemberService(TransactionManager tm, MemberRepository members, AuditRepository audit, AppClock clock) {
        this.tm = tm;
        this.members = members;
        this.audit = new Audit(audit);
        this.clock = clock;
    }

    public Member registerMember(MemberInput input) {
        return tm.write(tx -> registerMember(tx, input, clock.now()));
    }

    Member registerMember(Tx tx, MemberInput input, Instant now) {
        if (members.findByNo(tx, input.memberNo()).isPresent()) {
            throw new ConflictException("member number " + input.memberNo() + " is already registered");
        }
        Member m = members.insert(tx, input, now);
        audit.record(tx, AuditAction.MEMBER_REGISTERED, "MEMBER", m.id(), now, "member_no=" + m.memberNo());
        return m;
    }

    /** Returns a new unused member number. */
    public String generateMemberNo(CodeGenerator generator) {
        return tm.read(tx -> {
            for (int attempt = 0; attempt < 10; attempt++) {
                String candidate = Identifiers.normalize(generator.next(), "member number");
                if (members.findByNo(tx, candidate).isEmpty()) {
                    return candidate;
                }
            }
            throw new ConflictException("could not generate a unique member number");
        });
    }

    /** Changes name and contact. The member number itself is immutable. */
    public Member editMember(String memberNo, String name, String contact) {
        String no = Identifiers.normalize(memberNo, "member number");
        String cleanName = Text.required(name, "name", MemberInput.NAME_MAX);
        String cleanContact = Text.optional(contact, "contact", MemberInput.CONTACT_MAX);
        return tm.write(tx -> {
            Instant now = clock.now();
            Member m = require(tx, no);
            Member updated = members.updateDetails(tx, m.id(), cleanName, cleanContact, now);
            audit.record(tx, AuditAction.MEMBER_UPDATED, "MEMBER", m.id(), now, "fields=name,contact");
            return updated;
        });
    }

    public Member deactivateMember(String memberNo) {
        String no = Identifiers.normalize(memberNo, "member number");
        return tm.write(tx -> {
            Instant now = clock.now();
            Member m = require(tx, no);
            if (!m.isActive()) {
                throw new ConflictException("member is already inactive");
            }
            Member updated = members.deactivate(tx, m.id(), now);
            audit.record(tx, AuditAction.MEMBER_DEACTIVATED, "MEMBER", m.id(), now, null);
            return updated;
        });
    }

    public Member findMember(String memberNo) {
        String no = Identifiers.normalize(memberNo, "member number");
        return tm.read(tx -> require(tx, no));
    }

    public Page<Member> listMembers(boolean includeInactive, int pageIndex) {
        return tm.read(tx -> members.list(tx, includeInactive, pageIndex, PAGE_SIZE));
    }

    private Member require(Tx tx, String memberNo) {
        return members.findByNo(tx, memberNo).orElseThrow(() -> new NotFoundException("member " + memberNo + " not found"));
    }
}
