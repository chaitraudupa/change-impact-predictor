package com.chaitra.changeimpact.engine.model;

import com.chaitra.changeimpact.domain.AvailabilityOption;
import com.chaitra.changeimpact.domain.BookingType;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

/** What happens to one booking under one scenario. */
public record BookingImpact(
        String bookingId,
        String name,
        BookingType type,
        String provider,
        ImpactStatus status,
        Availability availability,
        LocalDateTime originalStart,
        LocalDateTime originalEnd,
        LocalDateTime newStart,
        LocalDateTime newEnd,
        String chosenOption,
        List<String> triggeredBy,
        List<String> reasons,
        List<RejectedOption> rejectedOptions,
        List<AvailabilityOption> otherOptions,
        BigDecimal changeFee,
        BigDecimal priceDifference,
        BigDecimal totalCost,
        List<String> costNotes) {

    public boolean affected() {
        return status != ImpactStatus.UNAFFECTED;
    }
}
