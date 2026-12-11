package com.labnotebook.library.domain;

/** Validated member data. The member number is fixed once registered. */
public record MemberInput(String memberNo, String name, String contact) {
    public static final int NAME_MAX = 120;
    public static final int CONTACT_MAX = 120;

    public static MemberInput of(String memberNo, String name, String contact) {
        return new MemberInput(Identifiers.normalize(memberNo, "member number"),
                Text.required(name, "name", NAME_MAX),
                Text.optional(contact, "contact", CONTACT_MAX));
    }
}
