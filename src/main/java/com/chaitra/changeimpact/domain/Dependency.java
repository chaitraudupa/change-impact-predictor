package com.chaitra.changeimpact.domain;

/** A directed edge in the booking dependency graph: {@code target} depends on {@code source}. */
public record Dependency(String source, String target, DependencyRelation relation, int minutes, String description) {
}
