package com.chaitra.changeimpact.advisor;

import com.anthropic.client.AnthropicClient;
import com.chaitra.changeimpact.TestData;
import com.chaitra.changeimpact.config.LlmProperties;
import com.chaitra.changeimpact.domain.ChangeType;
import com.chaitra.changeimpact.domain.Itinerary;
import com.chaitra.changeimpact.engine.ImpactEngine;
import com.chaitra.changeimpact.engine.model.ScenarioResult;
import org.junit.jupiter.api.Test;
import org.springframework.http.converter.json.Jackson2ObjectMapperBuilder;

import java.time.Duration;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

/** The prompt is the contract with Claude: check it carries the engine's facts and nothing else. */
class LlmImpactAdvisorTest {

    @Test
    void userPromptContainsTheDeterministicFactsForEveryScenario() {
        Itinerary trip = TestData.trip();
        ImpactEngine engine = new ImpactEngine(TestData.availability());
        ScenarioResult keep = engine.simulate(trip, ChangeType.DELAY_DEPARTURE, 1, TestData.NOW);
        ScenarioResult shift = engine.simulate(trip, ChangeType.SHIFT_TRIP, 1, TestData.NOW);
        LlmImpactAdvisor advisor = new LlmImpactAdvisor(mock(AnthropicClient.class),
                new LlmProperties(true, "claude-opus-5-5", 16000, Duration.ofSeconds(30)),
                Jackson2ObjectMapperBuilder.json().build());

        String prompt = advisor.userPrompt(new AdviceContext(trip, keep.description(), List.of(keep, shift), TestData.NOW));

        assertThat(prompt)
                .contains("Leave Fri Dec 25 instead of Thu Dec 24")
                .contains("Closed on Christmas Day")
                .contains("\"totalExtraCost\" : 180")
                .contains("\"totalExtraCost\" : 844")
                .contains("Holiday Lights Bus Tour");
        assertThat(LlmImpactAdvisor.SYSTEM_PROMPT).contains("Never invent prices");
    }
}
