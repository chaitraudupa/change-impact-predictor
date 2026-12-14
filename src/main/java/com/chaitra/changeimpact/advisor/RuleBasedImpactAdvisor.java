package com.chaitra.changeimpact.advisor;

import com.chaitra.changeimpact.engine.model.BookingImpact;
import com.chaitra.changeimpact.engine.model.ImpactStatus;
import com.chaitra.changeimpact.engine.model.RejectedOption;
import com.chaitra.changeimpact.engine.model.ScenarioResult;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.text.NumberFormat;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Deterministic advisor used when no Anthropic API key is configured or Claude is unreachable.
 * Recommends the cheapest option with nothing left unresolved, and spells out the trade-off.
 */
@Component
public class RuleBasedImpactAdvisor implements ImpactAdvisor {

    public static final String SOURCE = "RULE_BASED";
    private static final DateTimeFormatter WHEN = DateTimeFormatter.ofPattern("EEE MMM d, HH:mm", Locale.US);

    @Override
    public Advice advise(AdviceContext context) {
        ScenarioResult requested = context.requested();
        List<BookingImpact> affected = requested.impacts().stream().filter(BookingImpact::affected).toList();

        String headline = "%s: %d of %d bookings change, about %s extra overall.".formatted(
                requested.description().replaceAll("\\.$", ""), requested.affectedCount(),
                requested.impacts().size(), money(requested.totalExtraCost()));

        String summary = affected.stream().map(this::describe).collect(Collectors.joining(" "));
        if (summary.isBlank()) {
            summary = "Nothing else in the trip depends on this change.";
        }

        ScenarioResult best = context.scenarios().stream()
                .sorted(Comparator.comparingInt(ScenarioResult::unresolvedCount)
                        .thenComparing(ScenarioResult::totalExtraCost))
                .findFirst()
                .orElse(requested);

        return new Advice(SOURCE, null, headline, summary, recommend(best, context.scenarios()), watchOuts(context), null);
    }

    private String describe(BookingImpact i) {
        String when = i.newStart() == null ? "" : WHEN.format(i.newStart());
        return switch (i.status()) {
            case RESCHEDULED -> "%s moves to %s (%s).".formatted(i.name(), when, costPhrase(i));
            case ALTERNATIVE -> "%s can't simply move, so the best option is %s (%s).".formatted(
                    i.name(), i.chosenOption(), costPhrase(i));
            case UNRESOLVED -> "%s has no workable slot; cancelling costs %s.".formatted(i.name(), money(i.totalCost()));
            case UNAFFECTED -> "";
        };
    }

    private String costPhrase(BookingImpact i) {
        if (i.changeFee().signum() > 0 && i.priceDifference().signum() < 0) {
            return "%s change fee, offset by %s you no longer pay: net %s".formatted(
                    money(i.changeFee()), money(i.priceDifference().negate()), money(i.totalCost()));
        }
        if (i.totalCost().signum() == 0) {
            return "no extra cost";
        }
        return i.totalCost().signum() > 0 ? money(i.totalCost()) + " extra" : money(i.totalCost().negate()) + " saved";
    }

    private String recommend(ScenarioResult best, List<ScenarioResult> all) {
        StringBuilder sb = new StringBuilder("Go with \"").append(best.name()).append("\": ")
                .append(best.description()).append(" Extra cost ").append(money(best.totalExtraCost()));
        if (best.hotelNightsChange() != 0) {
            sb.append(", ").append(Math.abs(best.hotelNightsChange())).append(" hotel night")
                    .append(Math.abs(best.hotelNightsChange()) == 1 ? "" : "s")
                    .append(best.hotelNightsChange() < 0 ? " fewer" : " more");
        }
        sb.append('.');
        for (ScenarioResult other : all) {
            if (other == best) {
                continue;
            }
            BigDecimal delta = other.totalExtraCost().subtract(best.totalExtraCost());
            sb.append(" \"").append(other.name()).append("\" costs ").append(money(delta.abs()))
                    .append(delta.signum() >= 0 ? " more" : " less");
            if (other.hotelNightsChange() != best.hotelNightsChange()) {
                long nights = other.hotelNightsChange() - best.hotelNightsChange();
                sb.append(" but gives you ").append(Math.abs(nights)).append(nights > 0 ? " more" : " fewer")
                        .append(Math.abs(nights) == 1 ? " night" : " nights").append(" in the city");
            }
            if (other.unresolvedCount() > 0) {
                sb.append(" and leaves ").append(other.unresolvedCount()).append(" booking(s) unresolved");
            }
            sb.append('.');
        }
        return sb.toString();
    }

    private List<String> watchOuts(AdviceContext context) {
        Set<String> notes = new LinkedHashSet<>();
        for (BookingImpact i : context.requested().impacts()) {
            for (RejectedOption r : i.rejectedOptions()) {
                notes.add(i.name() + ": skipped " + r.label() + " — " + r.reason());
            }
            if (i.changeFee().signum() > 0) {
                notes.add(i.name() + ": the free-change deadline has passed, so a " + money(i.changeFee()) + " fee applies.");
            }
            if (i.status() == ImpactStatus.UNRESOLVED) {
                notes.add(i.name() + ": call " + i.provider() + " before cancelling; they may hold a waitlist.");
            }
        }
        notes.add("Nothing has been rebooked yet: these are predictions to confirm with each supplier.");
        return new ArrayList<>(notes);
    }

    private static String money(BigDecimal amount) {
        return NumberFormat.getCurrencyInstance(Locale.US).format(amount);
    }
}
