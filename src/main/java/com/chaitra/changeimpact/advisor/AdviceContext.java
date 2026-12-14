package com.chaitra.changeimpact.advisor;

import com.chaitra.changeimpact.domain.Itinerary;
import com.chaitra.changeimpact.engine.model.ScenarioResult;

import java.time.LocalDateTime;
import java.util.List;

/** Everything an advisor needs: the trip, the requested scenario first, then the other options. */
public record AdviceContext(Itinerary itinerary, String requestedChange, List<ScenarioResult> scenarios, LocalDateTime now) {

    public ScenarioResult requested() {
        return scenarios.getFirst();
    }
}
