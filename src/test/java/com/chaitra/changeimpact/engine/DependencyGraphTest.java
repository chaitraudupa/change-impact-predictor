package com.chaitra.changeimpact.engine;

import com.chaitra.changeimpact.TestData;
import com.chaitra.changeimpact.domain.Booking;
import com.chaitra.changeimpact.domain.Dependency;
import com.chaitra.changeimpact.domain.DependencyRelation;
import com.chaitra.changeimpact.domain.Itinerary;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class DependencyGraphTest {

    private final Itinerary trip = TestData.trip();

    @Test
    void topologicalOrderPlacesEverySourceBeforeItsDependents() {
        List<String> order = new DependencyGraph(trip).topologicalOrder().stream().map(Booking::id).toList();

        assertThat(order).hasSameSizeAs(trip.bookings());
        for (Dependency d : trip.dependencies()) {
            assertThat(order.indexOf(d.source())).as(d.toString()).isLessThan(order.indexOf(d.target()));
        }
    }

    @Test
    void ripplesFromOutboundFlightReachEverythingThatDependsOnArrival() {
        Set<String> downstream = new DependencyGraph(trip).downstreamOf(List.of("FL-OUT"));

        assertThat(downstream).containsExactlyInAnyOrder("FL-OUT", "TR-IN", "HT-1", "DN-1", "AC-1", "AC-2", "CR-1");
    }

    @Test
    void rejectsCyclicDependencies() {
        List<Dependency> deps = new ArrayList<>(trip.dependencies());
        deps.add(new Dependency("TR-IN", "FL-OUT", DependencyRelation.FOLLOWS_END, 0, "cycle"));
        Itinerary cyclic = new Itinerary(trip.id(), trip.title(), trip.traveller(), trip.destination(),
                trip.outboundFlightId(), trip.returnFlightId(), trip.bookings(), deps);

        assertThatThrownBy(() -> new DependencyGraph(cyclic).topologicalOrder())
                .isInstanceOf(InvalidItineraryException.class)
                .hasMessageContaining("cycle");
    }

    @Test
    void rejectsEdgesToUnknownBookings() {
        List<Dependency> deps = List.of(new Dependency("FL-OUT", "NOPE", DependencyRelation.AFTER_ARRIVAL, 0, "bad"));
        Itinerary broken = new Itinerary(trip.id(), trip.title(), trip.traveller(), trip.destination(),
                trip.outboundFlightId(), trip.returnFlightId(), trip.bookings(), deps);

        assertThatThrownBy(() -> new DependencyGraph(broken)).isInstanceOf(InvalidItineraryException.class);
    }
}
