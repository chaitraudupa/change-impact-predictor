package com.chaitra.changeimpact.engine.model;

import java.time.LocalDateTime;

/** A slot the engine considered and skipped, with the reason (sold out, closed, clashes with X...). */
public record RejectedOption(String label, LocalDateTime start, LocalDateTime end, String reason) {
}
