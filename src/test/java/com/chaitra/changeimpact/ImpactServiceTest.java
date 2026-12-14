package com.chaitra.changeimpact;

import com.chaitra.changeimpact.ImpactReport.Advice;
import com.chaitra.changeimpact.ImpactReport.BookingImpact;
import com.chaitra.changeimpact.ImpactReport.ChangeRequest;
import com.chaitra.changeimpact.ImpactReport.Scenario;
import com.fasterxml.jackson.databind.json.JsonMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.NoSuchElementException;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class ImpactServiceTest {

    private static final String TRIP = "nyc-holiday-2026";
    private static final ZoneId ZONE = ZoneId.of("America/New_York");

    private final LlmClient llm = mock(LlmClient.class);
    private ImpactService service;

    @BeforeEach
    void setUp() throws Exception {
        when(llm.advise(any(), any())).thenReturn(Optional.empty()); // no API key: rules explain
        service = serviceAt(LocalDateTime.of(2026, 12, 14, 9, 0));
    }

    private ImpactService serviceAt(LocalDateTime now) throws Exception {
        Clock clock = Clock.fixed(now.atZone(ZONE).toInstant(), ZONE);
        return new ImpactService(JsonMapper.builder().findAndAddModules().build(), llm, clock);
    }

    private static BookingImpact impact(Scenario s, String id) {
        return s.impacts().stream().filter(i -> i.id().equals(id)).findFirst().orElseThrow();
    }

    @Test
    void leavingOnDec25RipplesThroughFiveBookings() {
        Scenario s = service.analyze(new ChangeRequest(TRIP, 1, 0)).requested();

        assertThat(s.affected()).isEqualTo(5);
        assertThat(s.clashesAvoided()).isEqualTo(2);
        assertThat(s.hotelNightsChange()).isEqualTo(-1);
        assertThat(s.changeFees()).isEqualByComparingTo("429");
        assertThat(s.priceDifference()).isEqualByComparingTo("-249");
        assertThat(s.extraCost()).isEqualByComparingTo("180");

        assertThat(impact(s, "FL-OUT").status()).isEqualTo("MOVED");
        assertThat(impact(s, "FL-OUT").cost()).isEqualByComparingTo("0"); // cheaper fare becomes credit

        BookingImpact pickup = impact(s, "TR-IN");
        assertThat(pickup.status()).isEqualTo("ALTERNATIVE");
        assertThat(pickup.newStart()).isEqualTo(LocalDateTime.of(2026, 12, 25, 18, 30));
        assertThat(pickup.skipped()).anyMatch(r -> r.contains("Reduced Christmas Day fleet"));

        assertThat(impact(s, "DN-1").choice()).startsWith("Hudson Grill");
        assertThat(impact(s, "DN-1").cost()).isEqualByComparingTo("55");

        BookingImpact show = impact(s, "AC-1");
        assertThat(show.newStart()).isEqualTo(LocalDateTime.of(2026, 12, 26, 19, 30));
        assertThat(show.skipped()).anyMatch(r -> r.contains("clashes with Holiday Lights Bus Tour"));
        assertThat(show.cost()).isEqualByComparingTo("90");

        assertThat(impact(s, "CR-1").status()).isEqualTo("UNAFFECTED");
        assertThat(impact(s, "FL-RET").status()).isEqualTo("UNAFFECTED");
    }

    @Test
    void shiftingTheWholeTripIsOfferedAsTheAlternative() {
        ImpactReport report = service.analyze(new ChangeRequest(TRIP, 1, 0));

        assertThat(report.alternatives()).hasSize(1);
        Scenario shift = report.alternatives().getFirst();
        assertThat(shift.name()).isEqualTo("Shift the whole trip");
        assertThat(shift.hotelNightsChange()).isZero();
        assertThat(shift.extraCost()).isEqualByComparingTo("844");
        assertThat(impact(shift, "FL-RET").cost()).isEqualByComparingTo("260");
        assertThat(impact(shift, "TR-OUT").cost()).isEqualByComparingTo("15");
        assertThat(impact(shift, "HT-1").cost()).isEqualByComparingTo("389");
    }

    @Test
    void changingEarlyAvoidsTheFeesThatHaveAFreeWindow() throws Exception {
        Scenario s = serviceAt(LocalDateTime.of(2026, 12, 1, 9, 0)).analyze(new ChangeRequest(TRIP, 1, 0)).requested();

        assertThat(impact(s, "HT-1").changeFee()).isEqualByComparingTo("0");
        assertThat(impact(s, "DN-1").changeFee()).isEqualByComparingTo("0");
        assertThat(impact(s, "AC-1").changeFee()).isEqualByComparingTo("50"); // theatre never changes for free
    }

    @Test
    void flyingHomeLaterAddsAHotelNight() {
        Scenario s = service.analyze(new ChangeRequest(TRIP, 0, 1)).requested();

        assertThat(s.hotelNightsChange()).isEqualTo(1);
        assertThat(impact(s, "FL-OUT").status()).isEqualTo("UNAFFECTED");
        assertThat(impact(s, "TR-OUT").status()).isEqualTo("MOVED");
    }

    @Test
    void rulesRecommendTheCheaperOptionWhenNoLlmIsConfigured() {
        Advice advice = service.analyze(new ChangeRequest(TRIP, 1, 0)).advice();

        assertThat(advice.source()).isEqualTo("RULES");
        assertThat(advice.headline()).contains("5 of 9 bookings change", "$180.00");
        assertThat(advice.recommendation()).startsWith("Go with \"Leave later, keep the return date\"");
    }

    @Test
    void usesTheLlmAdviceWhenItAnswers() {
        Advice fromLlm = new Advice("LLM", "claude-opus-5-5", "h", "s", "r");
        when(llm.advise(any(), any())).thenReturn(Optional.of(fromLlm));

        assertThat(service.analyze(new ChangeRequest(TRIP, 1, 0)).advice()).isEqualTo(fromLlm);
    }

    @Test
    void unknownTripIsReported() {
        assertThatThrownBy(() -> service.getTrip("nope")).isInstanceOf(NoSuchElementException.class);
    }

    @Test
    void noChangeMeansNothingIsAffected() {
        Scenario s = service.analyze(new ChangeRequest(TRIP, 0, 0)).requested();
        assertThat(s.affected()).isZero();
        assertThat(s.extraCost()).isEqualByComparingTo(BigDecimal.ZERO);
    }
}
