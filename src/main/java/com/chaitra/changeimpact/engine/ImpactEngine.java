package com.chaitra.changeimpact.engine;

import com.chaitra.changeimpact.domain.AvailabilityOption;
import com.chaitra.changeimpact.domain.Booking;
import com.chaitra.changeimpact.domain.BookingType;
import com.chaitra.changeimpact.domain.CancellationPolicy;
import com.chaitra.changeimpact.domain.ChangeType;
import com.chaitra.changeimpact.domain.Dependency;
import com.chaitra.changeimpact.domain.Itinerary;
import com.chaitra.changeimpact.domain.TimeWindow;
import com.chaitra.changeimpact.engine.model.Availability;
import com.chaitra.changeimpact.engine.model.BookingImpact;
import com.chaitra.changeimpact.engine.model.ImpactStatus;
import com.chaitra.changeimpact.engine.model.RejectedOption;
import com.chaitra.changeimpact.engine.model.ScenarioResult;
import com.chaitra.changeimpact.repository.AvailabilityRepository;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.text.NumberFormat;
import java.time.Duration;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Predicate;

/**
 * Deterministic ripple calculator. Given a trip and one change (which moves one or both flights),
 * it walks the booking dependency graph in topological order and, for every booking downstream of
 * the change:
 * <ol>
 *     <li>derives where the dependency rules say it must now be (the "proposed" slot),</li>
 *     <li>tries that slot, then the supplier's other options, skipping any that are sold out,
 *     closed, break a dependency rule, or clash with something the traveller is already doing,</li>
 *     <li>prices the result from the supplier's change policy and the price difference.</li>
 * </ol>
 * No LLM is involved here: the numbers are reproducible and testable. Claude only explains them.
 */
@Component
public class ImpactEngine {

    /** Padding between two things the traveller must attend in person. */
    static final Duration TRAVEL_BUFFER = Duration.ofMinutes(30);
    /** How far a pickup or drop-off may drift from its ideal time and still be acceptable. */
    static final Duration TRANSFER_TOLERANCE = Duration.ofMinutes(150);

    private static final DateTimeFormatter WHEN = DateTimeFormatter.ofPattern("EEE MMM d, HH:mm", Locale.US);
    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("EEE MMM d", Locale.US);

    private final AvailabilityRepository availabilityRepository;

    public ImpactEngine(AvailabilityRepository availabilityRepository) {
        this.availabilityRepository = availabilityRepository;
    }

    public ScenarioResult simulate(Itinerary itinerary, ChangeType changeType, int days, LocalDateTime now) {
        Map<String, Integer> rootShifts = changeType.rootShifts(itinerary, days);
        DependencyGraph graph = new DependencyGraph(itinerary);
        Set<String> downstream = graph.downstreamOf(rootShifts.keySet());

        List<Booking> order = graph.topologicalOrder();

        // Pass 1 (dry run): where do the dependency rules alone push each booking? Anything that
        // stays put is a fixed point the traveller is committed to, so moved bookings must avoid it.
        Map<String, TimeWindow> dryWindows = new HashMap<>();
        for (Booking booking : order) {
            dryWindows.put(booking.id(), downstream.contains(booking.id())
                    ? new Placer(itinerary, graph, booking, rootShifts.get(booking.id()), dryWindows, Map.of(), now).required()
                    : booking.window());
        }

        // Things the traveller must be present for whose time is settled. Fixed points start here;
        // moved bookings join (or replace their old slot) as they are placed in pass 2.
        Map<String, TimeWindow> occupied = new LinkedHashMap<>();
        itinerary.bookings().stream()
                .filter(b -> b.type().occupiesTraveller() && dryWindows.get(b.id()).equals(b.window()))
                .forEach(b -> occupied.put(b.id(), b.window()));

        Map<String, TimeWindow> finalWindows = new HashMap<>();

        List<BookingImpact> impacts = new ArrayList<>();
        int clashesAvoided = 0;
        for (Booking booking : order) {
            Placement placement;
            if (downstream.contains(booking.id())) {
                placement = new Placer(itinerary, graph, booking, rootShifts.get(booking.id()),
                        finalWindows, occupied, now).place();
            } else {
                placement = new Placement(booking.window(),
                        unaffected(booking, List.of("Not linked to the flight(s) you are changing.")), 0);
            }
            finalWindows.put(booking.id(), placement.window());
            if (booking.type().occupiesTraveller()) {
                occupied.put(booking.id(), placement.window());
            }
            impacts.add(placement.impact());
            clashesAvoided += placement.clashes();
        }
        impacts.sort(Comparator.comparing(BookingImpact::originalStart).thenComparing(BookingImpact::bookingId));
        return summarise(itinerary, changeType, days, impacts, clashesAvoided, finalWindows);
    }

    private ScenarioResult summarise(Itinerary itinerary, ChangeType changeType, int days,
                                     List<BookingImpact> impacts, int clashesAvoided,
                                     Map<String, TimeWindow> finalWindows) {
        BigDecimal fees = sum(impacts, BookingImpact::changeFee);
        BigDecimal diff = sum(impacts, BookingImpact::priceDifference);
        long nightsChange = impacts.stream()
                .filter(i -> i.type() == BookingType.HOTEL && i.status() != ImpactStatus.UNRESOLVED)
                .mapToLong(i -> nights(i.newStart(), i.newEnd()) - nights(i.originalStart(), i.originalEnd()))
                .sum();
        int affected = (int) impacts.stream().filter(BookingImpact::affected).count();
        int unresolved = (int) impacts.stream().filter(i -> i.status() == ImpactStatus.UNRESOLVED).count();

        Booking out = itinerary.booking(itinerary.outboundFlightId());
        Booking ret = itinerary.booking(itinerary.returnFlightId());
        TimeWindow newOut = finalWindows.get(out.id());
        TimeWindow newRet = finalWindows.get(ret.id());
        String description = "Leave " + DAY.format(newOut.start())
                + (newOut.start().toLocalDate().equals(out.start().toLocalDate()) ? " (as planned)" : " instead of " + DAY.format(out.start()))
                + ", fly home " + DAY.format(newRet.start())
                + (newRet.start().toLocalDate().equals(ret.start().toLocalDate()) ? " (as planned)" : " instead of " + DAY.format(ret.start()))
                + ".";
        String name = changeType.label() + " (" + days + (days == 1 ? " day)" : " days)");

        return new ScenarioResult(name, description, changeType, days, List.copyOf(impacts), affected, unresolved,
                clashesAvoided, nightsChange, fees, diff, fees.add(diff));
    }

    private static long nights(LocalDateTime start, LocalDateTime end) {
        return ChronoUnit.DAYS.between(start.toLocalDate(), end.toLocalDate());
    }

    private static BigDecimal sum(List<BookingImpact> impacts, java.util.function.Function<BookingImpact, BigDecimal> f) {
        return impacts.stream().map(f).reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    private static BookingImpact unaffected(Booking b, List<String> reasons) {
        return new BookingImpact(b.id(), b.name(), b.type(), b.provider(), ImpactStatus.UNAFFECTED, Availability.NOT_NEEDED,
                b.start(), b.end(), b.start(), b.end(), null, List.of(), reasons, List.of(), List.of(),
                BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, List.of());
    }

    private record Placement(TimeWindow window, BookingImpact impact, int clashes) {
    }

    private record Constraint(String description, Predicate<TimeWindow> test) {
    }

    private record Candidate(String label, TimeWindow window, AvailabilityOption option, boolean proposed) {
    }

    /** Places one booking that sits downstream of the change. One instance per booking per scenario. */
    private final class Placer {
        private final Itinerary itinerary;
        private final DependencyGraph graph;
        private final Booking booking;
        private final Integer rootShift;
        private final Map<String, TimeWindow> finalWindows;
        private final Map<String, TimeWindow> occupied;
        private final LocalDateTime now;

        private final List<Constraint> constraints = new ArrayList<>();
        private final List<String> triggeredBy = new ArrayList<>();
        private final List<String> reasons = new ArrayList<>();
        private final List<String> stillFits = new ArrayList<>();
        private TimeWindow required;

        Placer(Itinerary itinerary, DependencyGraph graph, Booking booking, Integer rootShift,
               Map<String, TimeWindow> finalWindows, Map<String, TimeWindow> occupied, LocalDateTime now) {
            this.itinerary = itinerary;
            this.graph = graph;
            this.booking = booking;
            this.rootShift = rootShift;
            this.finalWindows = finalWindows;
            this.occupied = occupied;
            this.now = now;
            this.required = booking.window();
        }

        /** Where the dependency rules alone put this booking, before availability and clashes. */
        TimeWindow required() {
            applyRootShift();
            graph.incoming(booking.id()).forEach(this::applyDependency);
            return required;
        }

        Placement place() {
            required();

            boolean moved = !required.equals(booking.window());
            Optional<String> clash = clashWith(booking.window());
            if (!moved && clash.isEmpty()) {
                List<String> why = stillFits.isEmpty() ? List.of("No dependency forces a change.") : stillFits;
                return new Placement(booking.window(), unaffected(booking, why), 0);
            }
            clash.filter(c -> !moved).ifPresent(c -> {
                reasons.add("Now clashes with " + c + ", which moved because of your change.");
            });
            return resolve();
        }

        private void applyRootShift() {
            if (rootShift == null) {
                return;
            }
            required = required.shiftDays(rootShift);
            triggeredBy.add("Your change");
            reasons.add("You asked to move this " + Math.abs(rootShift) + (Math.abs(rootShift) == 1 ? " day " : " days ")
                    + (rootShift > 0 ? "later" : "earlier") + ", to " + DAY.format(required.start()) + ".");
            var day = required.start().toLocalDate();
            constraints.add(new Constraint("must depart on " + DAY.format(required.start()),
                    w -> w.start().toLocalDate().equals(day)));
        }

        private void applyDependency(Dependency dep) {
            Booking source = itinerary.booking(dep.source());
            TimeWindow oldSrc = source.window();
            TimeWindow newSrc = finalWindows.get(source.id());
            boolean sourceMoved = !oldSrc.equals(newSrc);
            Duration gap = Duration.ofMinutes(dep.minutes());

            switch (dep.relation()) {
                case FOLLOWS_END -> {
                    Duration delta = Duration.between(oldSrc.end(), newSrc.end());
                    required = required.shift(delta);
                    LocalDateTime ideal = required.start();
                    constraints.add(new Constraint("must start between " + WHEN.format(ideal) + " and "
                            + WHEN.format(ideal.plus(TRANSFER_TOLERANCE)),
                            w -> !w.start().isBefore(ideal) && !w.start().isAfter(ideal.plus(TRANSFER_TOLERANCE))));
                    if (sourceMoved) {
                        trigger(source, source.name() + " now ends " + WHEN.format(newSrc.end())
                                + "; this was timed " + dep.minutes() + " min after it.");
                    }
                }
                case PRECEDES_START -> {
                    Duration delta = Duration.between(oldSrc.start(), newSrc.start());
                    required = required.shift(delta);
                    LocalDateTime ideal = required.start();
                    constraints.add(new Constraint("must start between " + WHEN.format(ideal.minus(TRANSFER_TOLERANCE))
                            + " and " + WHEN.format(ideal),
                            w -> !w.start().isAfter(ideal) && !w.start().isBefore(ideal.minus(TRANSFER_TOLERANCE))));
                    if (sourceMoved) {
                        trigger(source, source.name() + " now leaves " + WHEN.format(newSrc.start())
                                + "; this was timed " + dep.minutes() + " min before it.");
                    }
                }
                case CHECK_IN_ON_ARRIVAL -> {
                    long days = ChronoUnit.DAYS.between(oldSrc.end().toLocalDate(), newSrc.end().toLocalDate());
                    LocalDateTime start = required.start().plusDays(days);
                    required = new TimeWindow(start, required.end().isBefore(start) ? start : required.end());
                    var day = start.toLocalDate();
                    constraints.add(new Constraint("check-in must be " + DAY.format(start),
                            w -> w.start().toLocalDate().equals(day)));
                    if (days != 0) {
                        trigger(source, "You now arrive " + DAY.format(newSrc.end()) + ", so check-in moves to that day.");
                    }
                }
                case CHECK_OUT_ON_DEPARTURE -> {
                    long days = ChronoUnit.DAYS.between(oldSrc.start().toLocalDate(), newSrc.start().toLocalDate());
                    LocalDateTime end = required.end().plusDays(days);
                    required = new TimeWindow(required.start(), end.isBefore(required.start()) ? required.start() : end);
                    var day = end.toLocalDate();
                    constraints.add(new Constraint("check-out must be " + DAY.format(end),
                            w -> w.end().toLocalDate().equals(day)));
                    if (days != 0) {
                        trigger(source, "You now fly home " + DAY.format(newSrc.start()) + ", so check-out moves to that day.");
                    }
                }
                case AFTER_ARRIVAL -> {
                    LocalDateTime earliest = newSrc.end().plus(gap);
                    constraints.add(new Constraint("must start after " + WHEN.format(earliest)
                            + " (" + source.name() + " + " + dep.minutes() + " min)",
                            w -> !w.start().isBefore(earliest)));
                    if (required.start().isBefore(earliest)) {
                        TimeWindow before = required;
                        while (required.start().isBefore(earliest)) {
                            required = required.shiftDays(1);
                        }
                        trigger(source, source.name() + " now gets in " + WHEN.format(newSrc.end())
                                + ", too late for " + WHEN.format(before.start()) + ".");
                    } else if (sourceMoved) {
                        stillFits.add("Still fits: starts after " + source.name() + " gets in (" + WHEN.format(newSrc.end()) + ").");
                    }
                }
                case BEFORE_DEPARTURE -> {
                    LocalDateTime latest = newSrc.start().minus(gap);
                    constraints.add(new Constraint("must end before " + WHEN.format(latest)
                            + " (" + source.name() + " - " + dep.minutes() + " min)",
                            w -> !w.end().isAfter(latest)));
                    if (required.end().isAfter(latest)) {
                        TimeWindow before = required;
                        while (required.end().isAfter(latest)) {
                            required = required.shiftDays(-1);
                        }
                        trigger(source, source.name() + " now leaves " + WHEN.format(newSrc.start())
                                + ", too early for " + WHEN.format(before.start()) + ".");
                    } else if (sourceMoved) {
                        stillFits.add("Still fits: ends before " + source.name() + " leaves (" + WHEN.format(newSrc.start()) + ").");
                    }
                }
            }
        }

        private void trigger(Booking source, String reason) {
            if (!triggeredBy.contains(source.name())) {
                triggeredBy.add(source.name());
            }
            reasons.add(reason);
        }

        private Optional<String> clashWith(TimeWindow window) {
            if (!booking.type().occupiesTraveller()) {
                return Optional.empty();
            }
            return occupied.entrySet().stream()
                    .filter(e -> !e.getKey().equals(booking.id()))
                    .filter(e -> e.getValue().overlaps(window, TRAVEL_BUFFER))
                    .findFirst()
                    .map(e -> itinerary.booking(e.getKey()).name() + " (" + WHEN.format(e.getValue().start()) + ")");
        }

        private Placement resolve() {
            List<AvailabilityOption> options = availabilityRepository.findOptions(booking.id());
            List<Candidate> candidates = candidates(options);

            List<RejectedOption> rejected = new ArrayList<>();
            int clashes = 0;
            Candidate chosen = null;
            for (Candidate c : candidates) {
                String rejection = null;
                if (c.option() != null && !c.option().available()) {
                    rejection = c.option().note() != null ? c.option().note() : "Not available";
                } else {
                    Optional<Constraint> broken = constraints.stream().filter(k -> !k.test().test(c.window())).findFirst();
                    if (broken.isPresent()) {
                        rejection = "Doesn't fit: " + broken.get().description();
                    } else {
                        Optional<String> clash = clashWith(c.window());
                        if (clash.isPresent()) {
                            rejection = "Clashes with " + clash.get();
                            clashes++;
                        }
                    }
                }
                if (rejection == null) {
                    chosen = c;
                    break;
                }
                rejected.add(new RejectedOption(c.label(), c.window().start(), c.window().end(), rejection));
            }

            Candidate pick = chosen;
            List<AvailabilityOption> others = options.stream()
                    .filter(AvailabilityOption::available)
                    .filter(o -> pick == null || pick.option() == null || !o.id().equals(pick.option().id()))
                    .filter(o -> rejected.stream().noneMatch(r -> r.start().equals(o.start()) && r.label().equals(o.label())))
                    .toList();

            CancellationPolicy policy = booking.policyOrDefault();
            if (chosen == null) {
                BigDecimal fee = policy.cancellationFeeAt(now, booking.start());
                List<String> notes = new ArrayList<>();
                notes.add("No workable slot found: cancel (" + money(fee) + " fee) or ask " + booking.provider() + " for help.");
                return new Placement(booking.window(), impact(ImpactStatus.UNRESOLVED, Availability.UNAVAILABLE,
                        booking.window(), null, rejected, others, BigDecimal.ZERO, BigDecimal.ZERO, fee, notes), clashes);
            }

            Availability availability = chosen.option() != null ? Availability.CONFIRMED : Availability.UNCONFIRMED;
            if (availability == Availability.UNCONFIRMED) {
                reasons.add("No availability data for the new slot: confirm with " + booking.provider() + ".");
            }
            if (chosen.option() != null && chosen.option().note() != null) {
                reasons.add(chosen.option().note());
            }

            List<String> notes = new ArrayList<>();
            BigDecimal fee = policy.changeFeeAt(now, booking.start());
            if (fee.signum() > 0) {
                notes.add("Change fee " + money(fee) + ": " + policy.description());
            } else if (policy.isFreeChange(now, booking.start())) {
                notes.add("Free to change until " + WHEN.format(booking.start().minusHours(policy.freeChangeHoursBefore())) + ".");
            }
            BigDecimal newPrice = chosen.option() != null && chosen.option().price() != null
                    ? chosen.option().price()
                    : proratedPrice(chosen.window());
            BigDecimal diff = newPrice.subtract(booking.price());
            if (diff.signum() < 0 && !policy.refundsPriceDifference()) {
                notes.add(money(diff.negate()) + " cheaper, but the difference is not refunded (kept as credit).");
                diff = BigDecimal.ZERO;
            } else if (diff.signum() != 0) {
                notes.add("Price " + (diff.signum() > 0 ? "up " : "down ") + money(diff.abs()) + " (" + money(booking.price())
                        + " → " + money(newPrice) + ").");
            }

            ImpactStatus status = chosen.proposed() ? ImpactStatus.RESCHEDULED : ImpactStatus.ALTERNATIVE;
            return new Placement(chosen.window(), impact(status, availability, chosen.window(), chosen.label(),
                    rejected, others, fee, diff, fee.add(diff), notes), clashes);
        }

        private List<Candidate> candidates(List<AvailabilityOption> options) {
            List<Candidate> result = new ArrayList<>();
            Optional<AvailabilityOption> atProposed = options.stream().filter(o -> matches(o, required)).findFirst();
            String proposedLabel = atProposed.map(AvailabilityOption::label)
                    .orElse(booking.name() + ", moved to " + WHEN.format(required.start()));
            result.add(new Candidate(proposedLabel, required, atProposed.orElse(null), true));
            options.stream()
                    .filter(o -> atProposed.isEmpty() || !o.id().equals(atProposed.get().id()))
                    .filter(o -> !matches(o, booking.window()))
                    .forEach(o -> result.add(new Candidate(o.label(), o.window(), o, false)));
            return result;
        }

        private boolean matches(AvailabilityOption option, TimeWindow window) {
            return booking.type().isStay() ? option.window().sameDates(window) : option.start().equals(window.start());
        }

        private BigDecimal proratedPrice(TimeWindow newWindow) {
            long oldUnits = booking.window().nights();
            if (!booking.type().isStay() || oldUnits <= 0) {
                return booking.price();
            }
            return booking.price()
                    .multiply(BigDecimal.valueOf(newWindow.nights()))
                    .divide(BigDecimal.valueOf(oldUnits), 2, RoundingMode.HALF_UP);
        }

        private BookingImpact impact(ImpactStatus status, Availability availability, TimeWindow window, String chosenLabel,
                                     List<RejectedOption> rejected, List<AvailabilityOption> others,
                                     BigDecimal fee, BigDecimal diff, BigDecimal total, List<String> notes) {
            return new BookingImpact(booking.id(), booking.name(), booking.type(), booking.provider(), status, availability,
                    booking.start(), booking.end(), window.start(), window.end(), chosenLabel,
                    List.copyOf(triggeredBy), List.copyOf(reasons), List.copyOf(rejected), List.copyOf(others),
                    fee, diff, total, List.copyOf(notes));
        }
    }

    static String money(BigDecimal amount) {
        return NumberFormat.getCurrencyInstance(Locale.US).format(amount);
    }
}
