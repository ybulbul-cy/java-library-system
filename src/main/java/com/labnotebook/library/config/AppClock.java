package com.labnotebook.library.config;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.Year;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;

/**
 * Injectable time source. "Today" (loan due dates, overdue checks) is the local
 * date in the configured library time zone; stored timestamps are UTC instants
 * truncated to microseconds so that their text form sorts correctly.
 */
public final class AppClock {
    private final Clock clock;

    public AppClock(Clock clock) {
        this.clock = clock;
    }

    public static AppClock system(ZoneId zone) {
        return new AppClock(Clock.system(zone));
    }

    public static AppClock fixed(Instant instant, ZoneId zone) {
        return new AppClock(Clock.fixed(instant, zone));
    }

    public Instant now() {
        return clock.instant().truncatedTo(ChronoUnit.MICROS);
    }

    public LocalDate today() {
        return LocalDate.now(clock);
    }

    public Year currentYear() {
        return Year.now(clock);
    }

    public ZoneId zone() {
        return clock.getZone();
    }
}
