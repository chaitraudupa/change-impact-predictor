package com.chaitra.changeimpact.domain;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * Supplier terms for changing or cancelling a booking.
 *
 * @param freeChangeHoursBefore changes are free until this many hours before the booking starts;
 *                              {@code null} means changes are never free
 * @param changeFee             fee charged for a date/time change outside the free window
 * @param cancellationFee       fee charged for cancelling outside the free window
 * @param refundsPriceDifference whether a cheaper replacement is refunded (otherwise it becomes credit)
 * @param description           human-readable summary shown to the traveller
 */
public record CancellationPolicy(
        Integer freeChangeHoursBefore,
        BigDecimal changeFee,
        BigDecimal cancellationFee,
        boolean refundsPriceDifference,
        String description) {

    public static CancellationPolicy flexible() {
        return new CancellationPolicy(0, BigDecimal.ZERO, BigDecimal.ZERO, true, "Fully flexible");
    }

    public boolean isFreeChange(LocalDateTime now, LocalDateTime bookingStart) {
        return freeChangeHoursBefore != null && !now.isAfter(bookingStart.minusHours(freeChangeHoursBefore));
    }

    public BigDecimal changeFeeAt(LocalDateTime now, LocalDateTime bookingStart) {
        return isFreeChange(now, bookingStart) ? BigDecimal.ZERO : nullToZero(changeFee);
    }

    public BigDecimal cancellationFeeAt(LocalDateTime now, LocalDateTime bookingStart) {
        return isFreeChange(now, bookingStart) ? BigDecimal.ZERO : nullToZero(cancellationFee);
    }

    private static BigDecimal nullToZero(BigDecimal value) {
        return value == null ? BigDecimal.ZERO : value;
    }
}
