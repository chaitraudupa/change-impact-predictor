package com.chaitra.changeimpact.web.dto;

import com.chaitra.changeimpact.domain.ChangeType;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

/** "What if I make this one change?" e.g. {@code {"itineraryId":"nyc-holiday-2026","changeType":"DELAY_DEPARTURE","days":1}}. */
public record ChangeRequest(
        @NotBlank String itineraryId,
        @NotNull ChangeType changeType,
        @NotNull @Min(1) @Max(14) Integer days) {
}
