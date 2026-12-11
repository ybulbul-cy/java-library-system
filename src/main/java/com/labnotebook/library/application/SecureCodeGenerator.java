package com.labnotebook.library.application;

import java.security.SecureRandom;

/**
 * Generates unpredictable identifiers such as {@code 7QK2-M9TX-4HZD}: three
 * groups of four characters from the Crockford base-32 alphabet (no I, L, O,
 * U), i.e. 60 random bits from {@link SecureRandom}. The result always matches
 * {@code [A-Z0-9-]{3,32}}.
 */
public final class SecureCodeGenerator implements CodeGenerator {
    static final String ALPHABET = "0123456789ABCDEFGHJKMNPQRSTVWXYZ";
    private final SecureRandom random;

    public SecureCodeGenerator() {
        this(new SecureRandom());
    }

    SecureCodeGenerator(SecureRandom random) {
        this.random = random;
    }

    @Override
    public String next() {
        StringBuilder sb = new StringBuilder(14);
        for (int group = 0; group < 3; group++) {
            if (group > 0) {
                sb.append('-');
            }
            for (int i = 0; i < 4; i++) {
                sb.append(ALPHABET.charAt(random.nextInt(ALPHABET.length())));
            }
        }
        return sb.toString();
    }
}
