package com.chaitra.changeimpact.domain;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * A slot a supplier can offer for a booking on other dates or times, including ones that are sold
 * out or closed (so the app can explain why it was skipped). In production this would come from the
 * supplier's availability API rather than a JSON file.
 */
public record AvailabilityOption(
        String id,
        String bookingId,
        String label,
        String provider,
        LocalDateTime start,
        LocalDateTime end,
        BigDecimal price,
        boolean available,
        String note) {

    public TimeWindow window() {
        return new TimeWindow(start, end);
    }
}
