package com.chaitra.changeimpact;

import com.chaitra.changeimpact.domain.Itinerary;
import com.chaitra.changeimpact.repository.JsonAvailabilityRepository;
import com.chaitra.changeimpact.repository.JsonItineraryRepository;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.core.io.ClassPathResource;
import org.springframework.http.converter.json.Jackson2ObjectMapperBuilder;

import java.time.LocalDateTime;

/** Loads the bundled sample trip the same way the app does, for plain unit tests. */
public final class TestData {

    public static final String TRIP_ID = "nyc-holiday-2026";
    /** Ten days before the Dec 24 departure: inside the hotel's and restaurant's 14-day penalty window. */
    public static final LocalDateTime NOW = LocalDateTime.of(2026, 12, 14, 9, 0);

    private static final ObjectMapper MAPPER = Jackson2ObjectMapperBuilder.json().build();

    private TestData() {
    }

    public static JsonItineraryRepository itineraries() {
        return new JsonItineraryRepository(MAPPER, new ClassPathResource("data/itineraries.json"));
    }

    public static JsonAvailabilityRepository availability() {
        return new JsonAvailabilityRepository(MAPPER, new ClassPathResource("data/availability.json"));
    }

    public static Itinerary trip() {
        return itineraries().findById(TRIP_ID).orElseThrow();
    }
}
