package com.chaitra.changeimpact.web.dto;

import com.chaitra.changeimpact.advisor.Advice;
import com.chaitra.changeimpact.domain.ChangeType;
import com.chaitra.changeimpact.engine.model.ScenarioResult;

import java.time.LocalDateTime;
import java.util.List;

/** Response of POST /api/impact: the requested scenario, the other option(s), and the advice. */
public record ImpactReport(
        String itineraryId,
        ChangeType changeType,
        int days,
        String requestedChange,
        ScenarioResult requested,
        List<ScenarioResult> alternatives,
        Advice advice,
        LocalDateTime generatedAt) {
}
