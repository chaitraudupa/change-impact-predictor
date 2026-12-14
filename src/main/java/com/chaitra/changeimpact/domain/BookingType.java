package com.chaitra.changeimpact.domain;

/**
 * Kinds of booking in a plan. {@code occupiesTraveller} is true when the traveller must physically
 * be there for the booking's whole window, so two such bookings cannot overlap. Hotel stays and
 * rental cars run in the background and do not block other bookings.
 */
public enum BookingType {
    FLIGHT(true),
    AIRPORT_TRANSFER(true),
    HOTEL(false),
    CAR_RENTAL(false),
    RESTAURANT(true),
    ACTIVITY(true);

    private final boolean occupiesTraveller;

    BookingType(boolean occupiesTraveller) {
        this.occupiesTraveller = occupiesTraveller;
    }

    public boolean occupiesTraveller() {
        return occupiesTraveller;
    }

    /** Multi-day bookings priced per night/day, matched to alternatives by date rather than exact time. */
    public boolean isStay() {
        return this == HOTEL || this == CAR_RENTAL;
    }
}
