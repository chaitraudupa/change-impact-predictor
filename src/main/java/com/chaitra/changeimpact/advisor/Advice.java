package com.chaitra.changeimpact.advisor;

import java.util.List;

/**
 * Plain-language explanation of a change's ripple and which option to take.
 *
 * @param source     LLM or RULE_BASED, so the UI can say who wrote it
 * @param model      the Claude model used, or null for the rule-based advisor
 * @param fallbackReason why Claude was not used, when it was configured but failed
 */
public record Advice(
        String source,
        String model,
        String headline,
        String summary,
        String recommendation,
        List<String> watchOuts,
        String fallbackReason) {

    public Advice withFallbackReason(String reason) {
        return new Advice(source, model, headline, summary, recommendation, watchOuts, reason);
    }
}
