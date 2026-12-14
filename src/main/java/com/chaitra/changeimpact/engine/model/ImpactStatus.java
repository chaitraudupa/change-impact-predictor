package com.chaitra.changeimpact.engine.model;

public enum ImpactStatus {
    /** Nothing about this booking needs to change. */
    UNAFFECTED,
    /** Moved to exactly where the dependency rules say it should go. */
    RESCHEDULED,
    /** The rule-based slot was unavailable or clashed, so a different option was picked. */
    ALTERNATIVE,
    /** No workable slot was found: cancel it or call the supplier. */
    UNRESOLVED
}
