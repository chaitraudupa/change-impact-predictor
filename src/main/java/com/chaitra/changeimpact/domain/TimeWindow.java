package com.chaitra.changeimpact.domain;

import java.time.Duration;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.Objects;

/** A closed-open interval [start, end) in the traveller's local time at each location. */
public record TimeWindow(LocalDateTime start, LocalDateTime end) {

    public TimeWindow {
        Objects.requireNonNull(start, "start");
        Objects.requireNonNull(end, "end");
        if (end.isBefore(start)) {
            throw new IllegalArgumentException("end " + end + " is before start " + start);
        }
    }

    public TimeWindow shiftDays(long days) {
        return new TimeWindow(start.plusDays(days), end.plusDays(days));
    }

    public TimeWindow shift(Duration by) {
        return new TimeWindow(start.plus(by), end.plus(by));
    }

    public Duration duration() {
        return Duration.between(start, end);
    }

    public long nights() {
        return ChronoUnit.DAYS.between(start.toLocalDate(), end.toLocalDate());
    }

    /** True when the two windows overlap once each is padded by {@code buffer} for getting between places. */
    public boolean overlaps(TimeWindow other, Duration buffer) {
        return start.isBefore(other.end.plus(buffer)) && other.start.isBefore(end.plus(buffer));
    }

    public boolean sameDates(TimeWindow other) {
        return start.toLocalDate().equals(other.start.toLocalDate())
                && end.toLocalDate().equals(other.end.toLocalDate());
    }
}
