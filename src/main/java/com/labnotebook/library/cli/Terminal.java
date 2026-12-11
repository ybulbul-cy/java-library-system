package com.labnotebook.library.cli;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.PrintStream;
import java.io.UncheckedIOException;
import java.util.Locale;

/**
 * Line-based console. Every prompt accepts {@code cancel}, which aborts the
 * current operation without changing anything.
 */
final class Terminal {
    /** Thrown when the operator types {@code cancel}. */
    static final class Cancelled extends RuntimeException {
        private static final long serialVersionUID = 1L;

        Cancelled() {
            super("cancelled", null, false, false);
        }
    }

    /** Thrown when standard input is closed. */
    static final class EndOfInput extends RuntimeException {
        private static final long serialVersionUID = 1L;

        EndOfInput() {
            super("end of input", null, false, false);
        }
    }

    private final BufferedReader in;
    private final PrintStream out;

    Terminal(BufferedReader in, PrintStream out) {
        this.in = in;
        this.out = out;
    }

    PrintStream out() {
        return out;
    }

    void println(String text) {
        out.println(safe(text));
    }

    void println() {
        out.println();
    }

    /** Reads one line; returns it stripped. Throws {@link Cancelled} for "cancel". */
    String ask(String prompt) {
        out.print(prompt + ": ");
        out.flush();
        String line;
        try {
            line = in.readLine();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        if (line == null) {
            out.println();
            throw new EndOfInput();
        }
        String value = line.strip();
        if (value.equalsIgnoreCase("cancel")) {
            throw new Cancelled();
        }
        return value;
    }

    /** Like {@link #ask} but shows a default that an empty answer keeps. */
    String askOr(String prompt, String current) {
        String shown = current == null || current.isEmpty() ? "" : " [" + safe(current) + "]";
        String value = ask(prompt + shown);
        return value.isEmpty() ? current : value;
    }

    /** Asks until the answer is yes or no. */
    boolean confirm(String question) {
        while (true) {
            String a = ask(question + " (yes/no)").toLowerCase(Locale.ROOT);
            if (a.equals("yes") || a.equals("y")) {
                return true;
            }
            if (a.equals("no") || a.equals("n")) {
                return false;
            }
            out.println("Please answer yes or no (or cancel).");
        }
    }

    /** Asks for a choice from a fixed list; empty answer picks {@code dflt}. */
    String choose(String prompt, String dflt, String... options) {
        while (true) {
            String a = ask(prompt + " (" + String.join("/", options) + ") [" + dflt + "]").toLowerCase(Locale.ROOT);
            if (a.isEmpty()) {
                return dflt;
            }
            for (String o : options) {
                if (o.equals(a)) {
                    return o;
                }
            }
            out.println("Please choose one of: " + String.join(", ", options));
        }
    }

    long askId(String prompt) {
        while (true) {
            String a = ask(prompt);
            try {
                long v = Long.parseLong(a);
                if (v > 0) {
                    return v;
                }
            } catch (NumberFormatException e) {
                // fall through
            }
            out.println("Please enter a positive number (or cancel).");
        }
    }

    /** Removes control characters so stored or echoed text cannot drive the terminal. */
    static String safe(String text) {
        if (text == null) {
            return "";
        }
        StringBuilder sb = new StringBuilder(text.length());
        text.codePoints().forEach(cp -> {
            if (cp == '\n' || cp == '\t' || !(Character.isISOControl(cp) || cp == 0x2028 || cp == 0x2029
                    || (cp >= 0x202A && cp <= 0x202E) || (cp >= 0x2066 && cp <= 0x2069))) {
                sb.appendCodePoint(cp);
            }
        });
        return sb.toString();
    }
}
