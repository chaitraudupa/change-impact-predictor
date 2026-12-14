package com.chaitra.changeimpact;

import com.chaitra.changeimpact.ImpactReport.Advice;
import com.chaitra.changeimpact.ImpactReport.BookingImpact;
import com.chaitra.changeimpact.ImpactReport.ChangeRequest;
import com.chaitra.changeimpact.ImpactReport.Scenario;
import com.chaitra.changeimpact.Trip.Booking;
import com.chaitra.changeimpact.Trip.Link;
import com.chaitra.changeimpact.Trip.Slot;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.io.InputStream;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.text.NumberFormat;
import java.time.Clock;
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
import java.util.NoSuchElementException;

/**
 * Predicts the ripple of moving a trip's flights.
 *
 * <ol>
 *     <li><b>Propagate.</b> Each booking is linked to the flights (pickup after landing, hotel from
 *     arrival day to departure day, dinner during the trip...). Moving a flight tells us where each
 *     booking now has to be.</li>
 *     <li><b>Resolve.</b> For every booking that has to move, try that slot, then the supplier's other
 *     options, skipping any that are sold out, closed, outside the trip, or clash with something the
 *     traveller is already doing.</li>
 *     <li><b>Price.</b> Change fee from the supplier policy plus the price difference.</li>
 *     <li><b>Explain.</b> The LLM explains the result and recommends an option; rules do it when the
 *     LLM is not configured or fails.</li>
 * </ol>
 * Steps 1 to 3 are plain Java, so the numbers are deterministic and unit-tested.
 */
@Service
public class ImpactService {

    private static final Duration TRAVEL_BUFFER = Duration.ofMinutes(30);
    private static final Duration TRANSFER_TOLERANCE = Duration.ofMinutes(150);
    private static final DateTimeFormatter WHEN = DateTimeFormatter.ofPattern("EEE MMM d, HH:mm", Locale.US);
    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("EEE MMM d", Locale.US);

    private final Map<String, Trip> trips = new LinkedHashMap<>();
    private final LlmClient llm;
    private final Clock clock;

    public ImpactService(ObjectMapper mapper, LlmClient llm, Clock clock) throws IOException {
        this.llm = llm;
        this.clock = clock;
        try (InputStream in = new ClassPathResource("data/trips.json").getInputStream()) {
            mapper.readValue(in, new TypeReference<List<Trip>>() { }).forEach(t -> trips.put(t.id(), t));
        }
    }

    public Trip getTrip(String id) {
        Trip trip = trips.get(id);
        if (trip == null) {
            throw new NoSuchElementException("No trip with id '" + id + "'");
        }
        return trip;
    }

    public ImpactReport analyze(ChangeRequest request) {
        Trip trip = getTrip(request.tripId());
        LocalDateTime now = LocalDateTime.now(clock);

        Scenario requested = simulate(trip, request.departureShiftDays(), request.returnShiftDays(), now);
        List<Scenario> alternatives = new ArrayList<>();
        if (request.departureShiftDays() != 0 && request.returnShiftDays() == 0) {
            // The other sensible way to leave later: move the whole trip.
            alternatives.add(simulate(trip, request.departureShiftDays(), request.departureShiftDays(), now));
        }

        List<Scenario> all = new ArrayList<>(alternatives);
        all.addFirst(requested);
        Advice advice = llm.advise(trip, all).orElseGet(() -> ruleBasedAdvice(all));
        return new ImpactReport(requested, alternatives, advice);
    }

    // ---------------------------------------------------------------- simulation

    Scenario simulate(Trip trip, int departureShift, int returnShift, LocalDateTime now) {
        Booking out = trip.outbound();
        Booking ret = trip.inbound();
        LocalDateTime arrival = out.end().plusDays(departureShift);
        LocalDateTime departure = ret.start().plusDays(returnShift);
        Duration arrivalDelta = Duration.between(out.end(), arrival);
        Duration departureDelta = Duration.between(ret.start(), departure);

        // Step 1: where does each booking have to be now?
        Map<String, Window> required = new HashMap<>();
        Map<String, List<String>> reasons = new HashMap<>();
        for (Booking b : trip.bookings()) {
            List<String> why = new ArrayList<>();
            required.put(b.id(), requiredWindow(b, departureShift, returnShift, arrival, departure, arrivalDelta, departureDelta, why));
            reasons.put(b.id(), why);
        }

        // Things the traveller is committed to and that stay put. Moved bookings must not clash with them.
        Map<String, Window> busy = new LinkedHashMap<>();
        trip.bookings().stream()
                .filter(b -> b.needsTraveller() && required.get(b.id()).equals(window(b)))
                .forEach(b -> busy.put(b.id(), window(b)));

        // Step 2 and 3: resolve and price each booking, earliest first so it gets first pick of slots.
        List<BookingImpact> impacts = new ArrayList<>();
        int[] clashes = {0};
        trip.bookings().stream()
                .sorted(Comparator.comparing(Booking::start))
                .forEach(b -> impacts.add(resolve(trip, b, required.get(b.id()), reasons.get(b.id()),
                        arrival, departure, busy, clashes, now)));

        BigDecimal fees = impacts.stream().map(BookingImpact::changeFee).reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal diff = impacts.stream().map(BookingImpact::priceDifference).reduce(BigDecimal.ZERO, BigDecimal::add);
        long nights = impacts.stream().filter(i -> i.link() == Link.STAY && !i.status().equals("UNRESOLVED"))
                .mapToLong(i -> nights(i.newStart(), i.newEnd()))
                .sum()
                - trip.bookings().stream().filter(b -> b.link() == Link.STAY).mapToLong(b -> nights(b.start(), b.end())).sum();

        String name = returnShift == 0 ? "Leave later, keep the return date"
                : departureShift == returnShift ? "Shift the whole trip" : "Change both flights";
        String description = "Leave " + DAY.format(out.start().plusDays(departureShift))
                + (departureShift == 0 ? " (as planned)" : " instead of " + DAY.format(out.start()))
                + ", fly home " + DAY.format(departure)
                + (returnShift == 0 ? " (as planned)." : " instead of " + DAY.format(ret.start()) + ".");
        int affected = (int) impacts.stream().filter(i -> !i.status().equals("UNAFFECTED")).count();
        return new Scenario(name, description, impacts, affected, clashes[0], nights, fees, diff, fees.add(diff));
    }

    /** Step 1: apply the booking's link to the moved flights. Also records why it has to move. */
    private Window requiredWindow(Booking b, int departureShift, int returnShift, LocalDateTime arrival,
                                  LocalDateTime departure, Duration arrivalDelta, Duration departureDelta, List<String> why) {
        Window w = window(b);
        switch (b.link()) {
            case OUTBOUND -> {
                if (departureShift != 0) {
                    why.add("You asked to fly out on " + DAY.format(b.start().plusDays(departureShift)) + ".");
                }
                return w.plusDays(departureShift);
            }
            case RETURN -> {
                if (returnShift != 0) {
                    why.add("You asked to fly home on " + DAY.format(b.start().plusDays(returnShift)) + ".");
                }
                return w.plusDays(returnShift);
            }
            case PICKUP -> {
                if (!arrivalDelta.isZero()) {
                    why.add("Your flight now lands " + WHEN.format(arrival) + "; this was timed " + b.minutes() + " min after landing.");
                }
                return w.plus(arrivalDelta);
            }
            case DROPOFF -> {
                if (!departureDelta.isZero()) {
                    why.add("Your flight home now leaves " + WHEN.format(departure) + "; this was timed " + b.minutes() + " min before it.");
                }
                return w.plus(departureDelta);
            }
            case STAY -> {
                if (departureShift != 0) {
                    why.add("You now arrive " + DAY.format(arrival) + ", so check-in moves to that day.");
                }
                if (returnShift != 0) {
                    why.add("You now fly home " + DAY.format(departure) + ", so check-out moves to that day.");
                }
                return new Window(b.start().plusDays(departureShift), b.end().plusDays(returnShift));
            }
            case DURING_TRIP -> {
                LocalDateTime earliest = arrival.plusMinutes(b.minutes());
                LocalDateTime latest = departure.minusMinutes(b.minutes());
                Window moved = w;
                while (moved.start().isBefore(earliest)) {
                    moved = moved.plusDays(1);
                }
                while (moved.end().isAfter(latest)) {
                    moved = moved.plusDays(-1);
                }
                if (!moved.equals(w)) {
                    why.add(w.start().isBefore(earliest)
                            ? "You now land " + WHEN.format(arrival) + ", too late for " + WHEN.format(w.start()) + "."
                            : "You now fly home " + WHEN.format(departure) + ", too early for " + WHEN.format(w.start()) + ".");
                } else if (!arrivalDelta.isZero() || !departureDelta.isZero()) {
                    why.add("Still fits between your new arrival and departure.");
                }
                return moved;
            }
        }
        throw new IllegalStateException("Unknown link " + b.link());
    }

    /** Steps 2 and 3: pick a slot that works and price it. */
    private BookingImpact resolve(Trip trip, Booking b, Window target, List<String> reasons, LocalDateTime arrival,
                                  LocalDateTime departure, Map<String, Window> busy, int[] clashes, LocalDateTime now) {
        boolean mustMove = !target.equals(window(b));
        String clash = mustMove ? null : clashWith(trip, b, window(b), busy);
        if (!mustMove && clash == null) {
            return new BookingImpact(b.id(), b.name(), b.type(), b.link(), "UNAFFECTED", b.start(), b.start(), b.end(),
                    null, reasons.isEmpty() ? List.of("Not tied to the flight you changed.") : reasons, List.of(),
                    BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO);
        }
        if (clash != null) {
            reasons.add("Now clashes with " + clash + ".");
        }

        // Candidates: the slot the rules ask for first, then the supplier's other options.
        List<Slot> candidates = new ArrayList<>();
        Slot atTarget = b.optionsOrEmpty().stream().filter(o -> matches(b, o, target)).findFirst().orElse(null);
        candidates.add(atTarget != null ? atTarget
                : new Slot(b.name() + ", moved to " + WHEN.format(target.start()), target.start(), target.end(), null, true, null));
        b.optionsOrEmpty().stream().filter(o -> o != atTarget).forEach(candidates::add);

        List<String> skipped = new ArrayList<>();
        Slot chosen = null;
        for (Slot c : candidates) {
            Window w = new Window(c.start(), c.end());
            String problem;
            if (!c.available()) {
                problem = c.note() != null ? c.note() : "not available";
            } else if (!fits(b, w, target, arrival, departure)) {
                problem = "doesn't fit the new travel dates";
            } else if ((problem = clashWith(trip, b, w, busy)) != null) {
                problem = "clashes with " + problem;
                clashes[0]++;
            }
            if (problem == null) {
                chosen = c;
                break;
            }
            skipped.add(c.label() + ": " + problem);
        }

        boolean feeIsFree = b.freeChangeDays() != null && !now.isAfter(b.start().minusDays(b.freeChangeDays()));
        if (chosen == null) {
            return new BookingImpact(b.id(), b.name(), b.type(), b.link(), "UNRESOLVED", b.start(), b.start(), b.end(),
                    null, reasons, skipped, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO);
        }

        Window w = new Window(chosen.start(), chosen.end());
        if (b.needsTraveller()) {
            busy.put(b.id(), w);
        }
        if (chosen.note() != null) {
            reasons.add(chosen.note());
        }
        BigDecimal fee = feeIsFree ? BigDecimal.ZERO : b.changeFee();
        BigDecimal newPrice = chosen.price() != null ? chosen.price() : prorated(b, w);
        BigDecimal diff = newPrice.subtract(b.price());
        if (diff.signum() < 0 && !b.refundsDifference()) {
            reasons.add(money(diff.negate()) + " cheaper, but the difference is kept as credit, not refunded.");
            diff = BigDecimal.ZERO;
        }
        if (fee.signum() > 0) {
            reasons.add("Change fee " + money(fee) + ": " + b.policy());
        }
        String status = chosen == candidates.getFirst() ? "MOVED" : "ALTERNATIVE";
        return new BookingImpact(b.id(), b.name(), b.type(), b.link(), status, b.start(), w.start(), w.end(),
                chosen.label(), reasons, skipped, fee, diff, fee.add(diff));
    }

    /** Does a candidate slot still respect the booking's link to the moved flights? */
    private boolean fits(Booking b, Window w, Window target, LocalDateTime arrival, LocalDateTime departure) {
        return switch (b.link()) {
            case OUTBOUND, RETURN -> w.start().toLocalDate().equals(target.start().toLocalDate());
            case PICKUP -> !w.start().isBefore(target.start()) && !w.start().isAfter(target.start().plus(TRANSFER_TOLERANCE));
            case DROPOFF -> !w.start().isAfter(target.start()) && !w.start().isBefore(target.start().minus(TRANSFER_TOLERANCE));
            case STAY -> sameDates(w, target);
            case DURING_TRIP -> !w.start().isBefore(arrival.plusMinutes(b.minutes()))
                    && !w.end().isAfter(departure.minusMinutes(b.minutes()));
        };
    }

    private String clashWith(Trip trip, Booking b, Window w, Map<String, Window> busy) {
        if (!b.needsTraveller()) {
            return null;
        }
        return busy.entrySet().stream()
                .filter(e -> !e.getKey().equals(b.id()))
                .filter(e -> w.start().isBefore(e.getValue().end().plus(TRAVEL_BUFFER))
                        && e.getValue().start().isBefore(w.end().plus(TRAVEL_BUFFER)))
                .map(e -> trip.bookings().stream().filter(x -> x.id().equals(e.getKey())).findFirst().orElseThrow().name()
                        + " (" + WHEN.format(e.getValue().start()) + ")")
                .findFirst().orElse(null);
    }

    private static boolean matches(Booking b, Slot o, Window target) {
        return b.link() == Link.STAY ? sameDates(new Window(o.start(), o.end()), target) : o.start().equals(target.start());
    }

    private static boolean sameDates(Window a, Window b) {
        return a.start().toLocalDate().equals(b.start().toLocalDate()) && a.end().toLocalDate().equals(b.end().toLocalDate());
    }

    private static BigDecimal prorated(Booking b, Window w) {
        long old = nights(b.start(), b.end());
        if (b.link() != Link.STAY || old == 0) {
            return b.price();
        }
        return b.price().multiply(BigDecimal.valueOf(nights(w.start(), w.end()))).divide(BigDecimal.valueOf(old), 2, RoundingMode.HALF_UP);
    }

    private static long nights(LocalDateTime start, LocalDateTime end) {
        return ChronoUnit.DAYS.between(start.toLocalDate(), end.toLocalDate());
    }

    private static Window window(Booking b) {
        return new Window(b.start(), b.end());
    }

    private record Window(LocalDateTime start, LocalDateTime end) {
        Window plusDays(long days) {
            return new Window(start.plusDays(days), end.plusDays(days));
        }

        Window plus(Duration d) {
            return new Window(start.plus(d), end.plus(d));
        }
    }

    // ---------------------------------------------------------------- rule-based advice

    /** Used when no LLM is configured or it fails: recommend the cheapest option with nothing unresolved. */
    Advice ruleBasedAdvice(List<Scenario> scenarios) {
        Scenario asked = scenarios.getFirst();
        Scenario best = scenarios.stream()
                .min(Comparator.comparingLong((Scenario s) -> s.impacts().stream().filter(i -> i.status().equals("UNRESOLVED")).count())
                        .thenComparing(Scenario::extraCost))
                .orElse(asked);

        String headline = "%s %d of %d bookings change, about %s extra.".formatted(
                asked.description(), asked.affected(), asked.impacts().size(), money(asked.extraCost()));
        StringBuilder summary = new StringBuilder();
        for (BookingImpact i : asked.impacts()) {
            switch (i.status()) {
                case "MOVED" -> summary.append(i.name()).append(" moves to ").append(WHEN.format(i.newStart()));
                case "ALTERNATIVE" -> summary.append(i.name()).append(" can't simply move; best option: ").append(i.choice());
                case "UNRESOLVED" -> summary.append(i.name()).append(" has no workable slot; cancel or call the supplier");
                default -> {
                    continue;
                }
            }
            summary.append(" (").append(i.cost().signum() == 0 ? "no extra cost" : signed(i.cost())).append("). ");
        }

        StringBuilder rec = new StringBuilder("Go with \"" + best.name() + "\": " + money(best.extraCost()) + " extra");
        if (best.hotelNightsChange() != 0) {
            rec.append(", ").append(Math.abs(best.hotelNightsChange())).append(best.hotelNightsChange() < 0 ? " hotel night fewer" : " hotel night more");
        }
        rec.append('.');
        for (Scenario other : scenarios) {
            if (other != best) {
                BigDecimal delta = other.extraCost().subtract(best.extraCost());
                rec.append(" \"").append(other.name()).append("\" costs ").append(money(delta.abs()))
                        .append(delta.signum() >= 0 ? " more" : " less");
                long nights = other.hotelNightsChange() - best.hotelNightsChange();
                if (nights != 0) {
                    rec.append(" but gives you ").append(Math.abs(nights)).append(nights > 0 ? " more" : " fewer").append(" night in the city");
                }
                rec.append('.');
            }
        }
        return new Advice("RULES", null, headline, summary.toString().trim(), rec.toString());
    }

    private static String money(BigDecimal amount) {
        return NumberFormat.getCurrencyInstance(Locale.US).format(amount);
    }

    private static String signed(BigDecimal amount) {
        return (amount.signum() > 0 ? "+" : "-") + money(amount.abs());
    }
}
