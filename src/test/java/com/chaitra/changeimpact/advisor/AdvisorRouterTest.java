package com.chaitra.changeimpact.advisor;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AdvisorRouterTest {

    @Mock
    ImpactAdvisor llm;
    @Mock
    ImpactAdvisor ruleBased;
    @Mock
    AdviceContext context;

    private final Advice llmAdvice = new Advice("LLM", "claude-opus-5-5", "h", "s", "r", List.of(), null);
    private final Advice ruleAdvice = new Advice("RULE_BASED", null, "h", "s", "r", List.of(), null);

    @Test
    void usesRuleBasedAdviceWhenLlmIsNotConfigured() {
        when(ruleBased.advise(any())).thenReturn(ruleAdvice);
        AdvisorRouter router = new AdvisorRouter(null, ruleBased);

        assertThat(router.llmEnabled()).isFalse();
        assertThat(router.advise(context)).isSameAs(ruleAdvice);
    }

    @Test
    void usesLlmWhenConfigured() {
        when(llm.advise(context)).thenReturn(llmAdvice);
        AdvisorRouter router = new AdvisorRouter(llm, ruleBased);

        assertThat(router.advise(context)).isSameAs(llmAdvice);
        verify(ruleBased, never()).advise(any());
    }

    @Test
    void fallsBackToRulesWhenLlmFails() {
        when(llm.advise(context)).thenThrow(new IllegalStateException("boom"));
        when(ruleBased.advise(context)).thenReturn(ruleAdvice);
        AdvisorRouter router = new AdvisorRouter(llm, ruleBased);

        Advice advice = router.advise(context);

        assertThat(advice.source()).isEqualTo("RULE_BASED");
        assertThat(advice.fallbackReason()).isEqualTo("LLM unavailable: IllegalStateException");
    }
}
