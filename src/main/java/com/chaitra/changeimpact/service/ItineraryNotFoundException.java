package com.chaitra.changeimpact.service;

public class ItineraryNotFoundException extends RuntimeException {
    public ItineraryNotFoundException(String id) {
        super("No itinerary with id '" + id + "'");
    }
}
