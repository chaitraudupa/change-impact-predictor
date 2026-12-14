package com.chaitra.changeimpact.engine;

import com.chaitra.changeimpact.domain.Booking;
import com.chaitra.changeimpact.domain.Dependency;
import com.chaitra.changeimpact.domain.Itinerary;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.Deque;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.PriorityQueue;
import java.util.Set;

/**
 * Directed acyclic graph of bookings: an edge source -> target means "target depends on source".
 * The engine walks it in topological order so a booking is only placed after everything it
 * depends on has its final time.
 */
public final class DependencyGraph {

    private final Map<String, Booking> bookings = new HashMap<>();
    private final Map<String, List<Dependency>> incoming = new HashMap<>();
    private final Map<String, List<Dependency>> outgoing = new HashMap<>();

    public DependencyGraph(Itinerary itinerary) {
        itinerary.bookings().forEach(b -> bookings.put(b.id(), b));
        for (Dependency d : itinerary.dependencies()) {
            requireKnown(d.source(), d);
            requireKnown(d.target(), d);
            incoming.computeIfAbsent(d.target(), k -> new ArrayList<>()).add(d);
            outgoing.computeIfAbsent(d.source(), k -> new ArrayList<>()).add(d);
        }
    }

    private void requireKnown(String id, Dependency d) {
        if (!bookings.containsKey(id)) {
            throw new InvalidItineraryException("Dependency " + d + " refers to unknown booking " + id);
        }
    }

    public List<Dependency> incoming(String bookingId) {
        return incoming.getOrDefault(bookingId, List.of());
    }

    public List<Dependency> outgoing(String bookingId) {
        return outgoing.getOrDefault(bookingId, List.of());
    }

    /** Every booking reachable from the given roots, roots included: the ones a change might touch. */
    public Set<String> downstreamOf(Collection<String> roots) {
        Set<String> seen = new LinkedHashSet<>(roots);
        Deque<String> queue = new ArrayDeque<>(roots);
        while (!queue.isEmpty()) {
            for (Dependency d : outgoing(queue.poll())) {
                if (seen.add(d.target())) {
                    queue.add(d.target());
                }
            }
        }
        return seen;
    }

    /**
     * Kahn's algorithm. Ties are broken chronologically (then by id) so earlier bookings claim
     * contested time slots first, which keeps results deterministic and intuitive.
     */
    public List<Booking> topologicalOrder() {
        Map<String, Integer> inDegree = new HashMap<>();
        bookings.keySet().forEach(id -> inDegree.put(id, incoming(id).size()));

        Comparator<Booking> chronological = Comparator.comparing(Booking::start).thenComparing(Booking::id);
        PriorityQueue<Booking> ready = new PriorityQueue<>(chronological);
        inDegree.forEach((id, deg) -> {
            if (deg == 0) {
                ready.add(bookings.get(id));
            }
        });

        List<Booking> order = new ArrayList<>(bookings.size());
        while (!ready.isEmpty()) {
            Booking next = ready.poll();
            order.add(next);
            for (Dependency d : outgoing(next.id())) {
                if (inDegree.merge(d.target(), -1, Integer::sum) == 0) {
                    ready.add(bookings.get(d.target()));
                }
            }
        }
        if (order.size() != bookings.size()) {
            throw new InvalidItineraryException("Booking dependencies contain a cycle");
        }
        return order;
    }
}
