package com.chaitra.changeimpact.web.dto;

import com.chaitra.changeimpact.domain.Itinerary;

import java.time.LocalDateTime;

public record ItinerarySummary(String id, String title, String traveller, String destination,
                               LocalDateTime departure, LocalDateTime returnFlight, int bookings) {

    public static ItinerarySummary from(Itinerary it) {
        return new ItinerarySummary(it.id(), it.title(), it.traveller(), it.destination(),
                it.booking(it.outboundFlightId()).start(), it.booking(it.returnFlightId()).start(), it.bookings().size());
    }
}
