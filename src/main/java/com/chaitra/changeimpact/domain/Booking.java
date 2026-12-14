package com.chaitra.changeimpact.domain;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/** One reservation in the plan: a flight, a hotel stay, a pickup, a table, a ticket. */
public record Booking(
        String id,
        BookingType type,
        String name,
        String provider,
        String location,
        LocalDateTime start,
        LocalDateTime end,
        BigDecimal price,
        String confirmationCode,
        CancellationPolicy policy) {

    public TimeWindow window() {
        return new TimeWindow(start, end);
    }

    public CancellationPolicy policyOrDefault() {
        return policy == null ? CancellationPolicy.flexible() : policy;
    }
}
