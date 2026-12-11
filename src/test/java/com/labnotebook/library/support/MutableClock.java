package com.labnotebook.library.support;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;

/** A test clock that can be moved forward. */
public final class MutableClock extends Clock {
    private volatile Instant instant;
    private final ZoneId zone;

    public MutableClock(Instant start, ZoneId zone) {
        this.instant = start;
        this.zone = zone;
    }

    @Override
    public ZoneId getZone() {
        return zone;
    }

    @Override
    public Clock withZone(ZoneId z) {
        return new MutableClock(instant, z);
    }

    @Override
    public Instant instant() {
        return instant;
    }

    public void advance(Duration d) {
        instant = instant.plus(d);
    }

    public void set(Instant i) {
        instant = i;
    }
}
