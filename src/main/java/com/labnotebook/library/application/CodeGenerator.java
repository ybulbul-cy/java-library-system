package com.labnotebook.library.application;

/** Source of new identifiers (inventory codes, member numbers). */
@FunctionalInterface
public interface CodeGenerator {
    String next();
}
