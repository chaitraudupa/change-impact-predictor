package com.chaitra.changeimpact.service;

import com.chaitra.changeimpact.advisor.Advice;
import com.chaitra.changeimpact.advisor.AdviceContext;
import com.chaitra.changeimpact.advisor.AdvisorRouter;
import com.chaitra.changeimpact.domain.ChangeType;
import com.chaitra.changeimpact.domain.Itinerary;
import com.chaitra.changeimpact.engine.ImpactEngine;
import com.chaitra.changeimpact.engine.model.ScenarioResult;
import com.chaitra.changeimpact.repository.ItineraryRepository;
import com.chaitra.changeimpact.web.dto.ChangeRequest;
import com.chaitra.changeimpact.web.dto.ImpactReport;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

/**
 * Orchestrates one "what if" question: simulate the requested change, simulate the other sensible
 * way of making it, then ask the advisor to explain and recommend.
 */
@Service
public class ImpactService {

    private final ItineraryRepository itineraries;
    private final ImpactEngine engine;
    private final AdvisorRouter advisor;
    private final Clock clock;

    public ImpactService(ItineraryRepository itineraries, ImpactEngine engine, AdvisorRouter advisor, Clock clock) {
        this.itineraries = itineraries;
        this.engine = engine;
        this.advisor = advisor;
        this.clock = clock;
    }

    public Itinerary getItinerary(String id) {
        return itineraries.findById(id).orElseThrow(() -> new ItineraryNotFoundException(id));
    }

    public List<Itinerary> listItineraries() {
        return itineraries.findAll();
    }

    public ImpactReport analyze(ChangeRequest request) {
        Itinerary itinerary = getItinerary(request.itineraryId());
        LocalDateTime now = LocalDateTime.now(clock);

        List<ScenarioResult> scenarios = new ArrayList<>();
        scenarios.add(engine.simulate(itinerary, request.changeType(), request.days(), now));
        request.changeType().counterpart()
                .map(alt -> engine.simulate(itinerary, alt, request.days(), now))
                .ifPresent(scenarios::add);

        ScenarioResult requested = scenarios.getFirst();
        Advice advice = advisor.advise(new AdviceContext(itinerary, requested.description(), scenarios, now));
        return new ImpactReport(itinerary.id(), request.changeType(), request.days(), requested.description(),
                requested, scenarios.subList(1, scenarios.size()), advice, now);
    }

    public List<ChangeType> supportedChanges() {
        return List.of(ChangeType.values());
    }
}
