package com.chaitra.changeimpact.engine.model;

import com.chaitra.changeimpact.domain.ChangeType;

import java.math.BigDecimal;
import java.util.List;

/** The full ripple of one way of making the change, with totals for side-by-side comparison. */
public record ScenarioResult(
        String name,
        String description,
        ChangeType changeType,
        int days,
        List<BookingImpact> impacts,
        int affectedCount,
        int unresolvedCount,
        int clashesAvoided,
        long hotelNightsChange,
        BigDecimal totalChangeFees,
        BigDecimal totalPriceDifference,
        BigDecimal totalExtraCost) {
}
