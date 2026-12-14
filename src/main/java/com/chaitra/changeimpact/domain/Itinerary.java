package com.chaitra.changeimpact.domain;

import java.util.List;
import java.util.Optional;

/** A trip: its bookings and the dependency edges that link them. */
public record Itinerary(
        String id,
        String title,
        String traveller,
        String destination,
        String outboundFlightId,
        String returnFlightId,
        List<Booking> bookings,
        List<Dependency> dependencies) {

    public Itinerary {
        bookings = bookings == null ? List.of() : List.copyOf(bookings);
        dependencies = dependencies == null ? List.of() : List.copyOf(dependencies);
    }

    public Optional<Booking> findBooking(String bookingId) {
        return bookings.stream().filter(b -> b.id().equals(bookingId)).findFirst();
    }

    public Booking booking(String bookingId) {
        return findBooking(bookingId)
                .orElseThrow(() -> new IllegalStateException("Itinerary " + id + " has no booking " + bookingId));
    }
}
