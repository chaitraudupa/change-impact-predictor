package com.chaitra.changeimpact;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

/** A trip: two flights and everything that hangs off them. Loaded from data/trips.json. */
public record Trip(String id, String title, String destination, List<Booking> bookings) {

    public Booking outbound() {
        return find(Link.OUTBOUND);
    }

    public Booking inbound() {
        return find(Link.RETURN);
    }

    private Booking find(Link link) {
        return bookings.stream().filter(b -> b.link() == link).findFirst()
                .orElseThrow(() -> new IllegalStateException("Trip " + id + " has no " + link + " flight"));
    }

    /**
     * How a booking depends on the flights. This is the dependency graph in its simplest form:
     * every booking is tied to the outbound flight, the return flight, or both.
     */
    public enum Link {
        /** The flight out. Moving it is the change. */
        OUTBOUND,
        /** The flight home. */
        RETURN,
        /** Starts {@code minutes} after landing and moves with the outbound flight (airport pickup). */
        PICKUP,
        /** Starts {@code minutes} before take-off and moves with the return flight (airport drop-off). */
        DROPOFF,
        /** Check-in on arrival day, check-out on departure day (hotel). */
        STAY,
        /** Must fit between landing + {@code minutes} and take-off - {@code minutes} (dinner, show, car). */
        DURING_TRIP
    }

    /**
     * One reservation, with its change policy and the supplier's other slots.
     *
     * @param freeChangeDays changes are free until this many days before start; null means never free
     * @param refundsDifference whether a cheaper replacement is refunded (otherwise it becomes credit)
     */
    public record Booking(
            String id,
            String type,
            String name,
            String provider,
            LocalDateTime start,
            LocalDateTime end,
            BigDecimal price,
            Link link,
            int minutes,
            BigDecimal changeFee,
            Integer freeChangeDays,
            boolean refundsDifference,
            String policy,
            List<Slot> options) {

        /** Hotels and rental cars run in the background; everything else needs the traveller there. */
        public boolean needsTraveller() {
            return !type.equals("HOTEL") && !type.equals("CAR_RENTAL");
        }

        public List<Slot> optionsOrEmpty() {
            return options == null ? List.of() : options;
        }
    }

    /** A slot the supplier could offer instead, including sold-out or closed ones. */
    public record Slot(String label, LocalDateTime start, LocalDateTime end, BigDecimal price, boolean available, String note) {
    }
}
