package com.chaitra.changeimpact.advisor;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

/**
 * Picks the advisor for each request: Claude when it is configured, the rule-based advisor otherwise.
 * Any Claude failure (network, rate limit, refusal, bad output) degrades to the rule-based advice,
 * so the endpoint never fails because the LLM did.
 */
@Service
public class AdvisorRouter {

    private static final Logger log = LoggerFactory.getLogger(AdvisorRouter.class);

    private final ImpactAdvisor llm;
    private final ImpactAdvisor ruleBased;

    @Autowired
    public AdvisorRouter(ObjectProvider<LlmImpactAdvisor> llm, RuleBasedImpactAdvisor ruleBased) {
        this(llm.getIfAvailable(), (ImpactAdvisor) ruleBased);
    }

    AdvisorRouter(ImpactAdvisor llm, ImpactAdvisor ruleBased) {
        this.llm = llm;
        this.ruleBased = ruleBased;
    }

    public boolean llmEnabled() {
        return llm != null;
    }

    public Advice advise(AdviceContext context) {
        if (llm == null) {
            return ruleBased.advise(context);
        }
        try {
            return llm.advise(context);
        } catch (RuntimeException e) {
            log.warn("Claude advice failed, using rule-based advice instead: {}", e.toString());
            return ruleBased.advise(context).withFallbackReason("LLM unavailable: " + e.getClass().getSimpleName());
        }
    }
}
