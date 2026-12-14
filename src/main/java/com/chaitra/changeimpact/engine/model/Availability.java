package com.chaitra.changeimpact.engine.model;

public enum Availability {
    /** The supplier's availability data lists the slot as open. */
    CONFIRMED,
    /** No availability data for the slot: assume open, but confirm with the supplier. */
    UNCONFIRMED,
    /** The slot is sold out or the venue is closed. */
    UNAVAILABLE,
    /** The booking is unaffected, so availability does not matter. */
    NOT_NEEDED
}
