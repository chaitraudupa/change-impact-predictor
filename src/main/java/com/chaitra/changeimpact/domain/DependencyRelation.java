package com.chaitra.changeimpact.domain;

/**
 * How a dependent booking (target) is tied to the booking it depends on (source).
 * {@code minutes} on the {@link Dependency} gives the gap or offset where relevant.
 */
public enum DependencyRelation {
    /** Target starts a fixed offset after the source ends (airport pickup after landing). Moves with it. */
    FOLLOWS_END,
    /** Target starts a fixed offset before the source starts (drop-off before a departing flight). Moves with it. */
    PRECEDES_START,
    /** Target's check-in date is the day the source arrives (hotel check-in on arrival day). */
    CHECK_IN_ON_ARRIVAL,
    /** Target's check-out date is the day the source departs (hotel check-out on departure day). */
    CHECK_OUT_ON_DEPARTURE,
    /** Target must start at least {@code minutes} after the source ends; only moves if violated. */
    AFTER_ARRIVAL,
    /** Target must end at least {@code minutes} before the source starts; only moves if violated. */
    BEFORE_DEPARTURE
}
