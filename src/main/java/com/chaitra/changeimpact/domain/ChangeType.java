package com.chaitra.changeimpact.domain;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;

/** The single change the traveller wants to make. Each one moves one or both flights. */
public enum ChangeType {
    DELAY_DEPARTURE("Leave later, keep the return date"),
    ADVANCE_DEPARTURE("Leave earlier, keep the return date"),
    DELAY_RETURN("Come back later"),
    ADVANCE_RETURN("Come back earlier"),
    SHIFT_TRIP("Shift the whole trip");

    private final String label;

    ChangeType(String label) {
        this.label = label;
    }

    public String label() {
        return label;
    }

    /** Which flights move, and by how many days (signed). These are the roots of the ripple. */
    public Map<String, Integer> rootShifts(Itinerary itinerary, int days) {
        Map<String, Integer> shifts = new LinkedHashMap<>();
        switch (this) {
            case DELAY_DEPARTURE -> shifts.put(itinerary.outboundFlightId(), days);
            case ADVANCE_DEPARTURE -> shifts.put(itinerary.outboundFlightId(), -days);
            case DELAY_RETURN -> shifts.put(itinerary.returnFlightId(), days);
            case ADVANCE_RETURN -> shifts.put(itinerary.returnFlightId(), -days);
            case SHIFT_TRIP -> {
                shifts.put(itinerary.outboundFlightId(), days);
                shifts.put(itinerary.returnFlightId(), days);
            }
        }
        return shifts;
    }

    /** The other sensible way to make the same move, offered side by side as an option. */
    public Optional<ChangeType> counterpart() {
        return switch (this) {
            case DELAY_DEPARTURE -> Optional.of(SHIFT_TRIP);
            case SHIFT_TRIP -> Optional.of(DELAY_DEPARTURE);
            case DELAY_RETURN, ADVANCE_DEPARTURE, ADVANCE_RETURN -> Optional.empty();
        };
    }
}
