package com.chaitra.changeimpact;

import com.chaitra.changeimpact.Trip.Link;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

/** Response of POST /api/impact: the change you asked for, the other way to do it, and the advice. */
public record ImpactReport(Scenario requested, List<Scenario> alternatives, Advice advice) {

    /** "What if I move my flights?" e.g. leave 1 day later and keep the return: {@code departureShiftDays=1}. */
    public record ChangeRequest(
            @NotBlank String tripId,
            @Min(-14) @Max(14) int departureShiftDays,
            @Min(-14) @Max(14) int returnShiftDays) {
    }

    /** The full ripple of one way of making the change. */
    public record Scenario(
            String name,
            String description,
            List<BookingImpact> impacts,
            int affected,
            int clashesAvoided,
            long hotelNightsChange,
            BigDecimal changeFees,
            BigDecimal priceDifference,
            BigDecimal extraCost) {
    }

    /** What happens to one booking. Status is UNAFFECTED, MOVED, ALTERNATIVE or UNRESOLVED. */
    public record BookingImpact(
            String id,
            String name,
            String type,
            Link link,
            String status,
            LocalDateTime oldStart,
            LocalDateTime newStart,
            LocalDateTime newEnd,
            String choice,
            List<String> reasons,
            List<String> skipped,
            BigDecimal changeFee,
            BigDecimal priceDifference,
            BigDecimal cost) {
    }

    /** Plain-language explanation. Source is LLM (with model) or RULES. */
    public record Advice(String source, String model, String headline, String summary, String recommendation) {
    }
}
