package com.chaitra.changeimpact.service;

import com.chaitra.changeimpact.advisor.Advice;
import com.chaitra.changeimpact.advisor.AdviceContext;
import com.chaitra.changeimpact.advisor.AdvisorRouter;
import com.chaitra.changeimpact.domain.ChangeType;
import com.chaitra.changeimpact.domain.Itinerary;
import com.chaitra.changeimpact.engine.ImpactEngine;
import com.chaitra.changeimpact.engine.model.ScenarioResult;
import com.chaitra.changeimpact.repository.ItineraryRepository;
import com.chaitra.changeimpact.web.dto.ChangeRequest;
import com.chaitra.changeimpact.web.dto.ImpactReport;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ImpactServiceTest {

    private static final LocalDateTime NOW = LocalDateTime.of(2026, 12, 14, 9, 0);

    @Mock
    ItineraryRepository repository;
    @Mock
    ImpactEngine engine;
    @Mock
    AdvisorRouter advisor;

    private ImpactService service;
    private final Itinerary trip = mock(Itinerary.class);

    @BeforeEach
    void setUp() {
        Clock clock = Clock.fixed(NOW.atZone(ZoneId.systemDefault()).toInstant(), ZoneId.systemDefault());
        service = new ImpactService(repository, engine, advisor, clock);
    }

    private static ScenarioResult scenario(ChangeType type, String description) {
        return new ScenarioResult(type.label(), description, type, 1, List.of(), 0, 0, 0, 0,
                BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO);
    }

    @Test
    void simulatesTheRequestedChangeAndItsCounterpartThenAsksForAdvice() {
        ScenarioResult keep = scenario(ChangeType.DELAY_DEPARTURE, "Leave Fri Dec 25 instead of Thu Dec 24");
        ScenarioResult shift = scenario(ChangeType.SHIFT_TRIP, "Shift everything");
        Advice advice = new Advice("RULE_BASED", null, "h", "s", "r", List.of(), null);
        when(repository.findById("trip")).thenReturn(Optional.of(trip));
        when(trip.id()).thenReturn("trip");
        when(engine.simulate(trip, ChangeType.DELAY_DEPARTURE, 1, NOW)).thenReturn(keep);
        when(engine.simulate(trip, ChangeType.SHIFT_TRIP, 1, NOW)).thenReturn(shift);
        when(advisor.advise(any())).thenReturn(advice);

        ImpactReport report = service.analyze(new ChangeRequest("trip", ChangeType.DELAY_DEPARTURE, 1));

        assertThat(report.requested()).isSameAs(keep);
        assertThat(report.alternatives()).containsExactly(shift);
        assertThat(report.advice()).isSameAs(advice);
        assertThat(report.requestedChange()).isEqualTo("Leave Fri Dec 25 instead of Thu Dec 24");
        assertThat(report.generatedAt()).isEqualTo(NOW);

        ArgumentCaptor<AdviceContext> ctx = ArgumentCaptor.forClass(AdviceContext.class);
        verify(advisor).advise(ctx.capture());
        assertThat(ctx.getValue().scenarios()).containsExactly(keep, shift);
    }

    @Test
    void changesWithoutACounterpartProduceASingleScenario() {
        when(repository.findById("trip")).thenReturn(Optional.of(trip));
        when(engine.simulate(trip, ChangeType.DELAY_RETURN, 2, NOW)).thenReturn(scenario(ChangeType.DELAY_RETURN, "x"));

        ImpactReport report = service.analyze(new ChangeRequest("trip", ChangeType.DELAY_RETURN, 2));

        assertThat(report.alternatives()).isEmpty();
        verify(engine, never()).simulate(eq(trip), eq(ChangeType.SHIFT_TRIP), any(Integer.class), any());
    }

    @Test
    void unknownItineraryIsReportedAndNothingIsSimulated() {
        when(repository.findById("missing")).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.analyze(new ChangeRequest("missing", ChangeType.DELAY_DEPARTURE, 1)))
                .isInstanceOf(ItineraryNotFoundException.class)
                .hasMessageContaining("missing");
        verifyNoInteractions(engine, advisor);
    }
}
