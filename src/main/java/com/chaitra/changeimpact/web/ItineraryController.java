package com.chaitra.changeimpact.web;

import com.chaitra.changeimpact.domain.Itinerary;
import com.chaitra.changeimpact.service.ImpactService;
import com.chaitra.changeimpact.web.dto.ItinerarySummary;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/itineraries")
public class ItineraryController {

    private final ImpactService service;

    public ItineraryController(ImpactService service) {
        this.service = service;
    }

    @GetMapping
    public List<ItinerarySummary> list() {
        return service.listItineraries().stream().map(ItinerarySummary::from).toList();
    }

    /** The full trip: bookings plus the dependency edges between them. */
    @GetMapping("/{id}")
    public Itinerary get(@PathVariable String id) {
        return service.getItinerary(id);
    }
}
