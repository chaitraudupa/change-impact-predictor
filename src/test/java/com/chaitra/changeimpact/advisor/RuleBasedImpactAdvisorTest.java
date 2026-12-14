package com.chaitra.changeimpact.advisor;

import com.chaitra.changeimpact.TestData;
import com.chaitra.changeimpact.domain.ChangeType;
import com.chaitra.changeimpact.domain.Itinerary;
import com.chaitra.changeimpact.engine.ImpactEngine;
import com.chaitra.changeimpact.engine.model.ScenarioResult;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class RuleBasedImpactAdvisorTest {

    private final ImpactEngine engine = new ImpactEngine(TestData.availability());
    private final RuleBasedImpactAdvisor advisor = new RuleBasedImpactAdvisor();

    @Test
    void recommendsTheCheaperOptionAndExplainsTheTradeOff() {
        Itinerary trip = TestData.trip();
        ScenarioResult keepReturn = engine.simulate(trip, ChangeType.DELAY_DEPARTURE, 1, TestData.NOW);
        ScenarioResult shiftAll = engine.simulate(trip, ChangeType.SHIFT_TRIP, 1, TestData.NOW);

        Advice advice = advisor.advise(new AdviceContext(trip, keepReturn.description(), List.of(keepReturn, shiftAll), TestData.NOW));

        assertThat(advice.source()).isEqualTo(RuleBasedImpactAdvisor.SOURCE);
        assertThat(advice.headline()).contains("5 of 9 bookings").contains("$180.00");
        assertThat(advice.recommendation())
                .startsWith("Go with \"Leave later, keep the return date (1 day)\"")
                .contains("$664.00 more")
                .contains("1 more night");
        assertThat(advice.summary()).contains("Hudson Grill");
        assertThat(advice.watchOuts()).anyMatch(w -> w.contains("Closed on Christmas Day"));
    }
}
