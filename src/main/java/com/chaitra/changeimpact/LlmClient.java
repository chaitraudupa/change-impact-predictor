package com.chaitra.changeimpact;

import com.anthropic.client.AnthropicClient;
import com.anthropic.client.okhttp.AnthropicOkHttpClient;
import com.anthropic.models.beta.AnthropicBeta;
import com.anthropic.models.beta.messages.MessageCreateParams;
import com.chaitra.changeimpact.ImpactReport.Advice;
import com.chaitra.changeimpact.ImpactReport.Scenario;
import com.fasterxml.jackson.annotation.JsonPropertyDescription;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.util.Map;
import java.util.Optional;

/**
 * Asks the LLM (Claude, through the Anthropic Java SDK) to explain the ripple and recommend an option.
 * It only explains: the numbers come from {@link ImpactService}. Returns empty when no API key is set
 * or the call fails, so the caller can fall back to rule-based advice.
 */
@Component
public class LlmClient {

    private static final Logger log = LoggerFactory.getLogger(LlmClient.class);

    static final String SYSTEM_PROMPT = """
            You explain the knock-on effects of a change to a trip. A deterministic engine has already worked out \
            which bookings move, which replacement slots were picked, why others were skipped, and the cost.
            Use only the facts and amounts in the data; never invent prices, availability or policies. Lead with what \
            the change breaks, then how it was fixed, then the cost. Mention holiday closures or surcharges when the \
            data shows them. Compare the scenarios and recommend exactly one by name. Plain, friendly sentences.""";

    /** The answer shape; the SDK turns this record into a JSON schema so the reply always parses. */
    record AdviceJson(
            @JsonPropertyDescription("One sentence on what the change does to the trip") String headline,
            @JsonPropertyDescription("A short paragraph on each affected booking and how it was resolved") String summary,
            @JsonPropertyDescription("Which scenario to choose, by name, and why") String recommendation) {
    }

    private final AnthropicClient client;
    private final String model;
    private final ObjectMapper mapper;

    public LlmClient(@Value("${ANTHROPIC_API_KEY:}") String apiKey,
                     @Value("${impact.llm.enabled:true}") boolean enabled,
                     @Value("${impact.llm.model:claude-opus-5-5}") String model,
                     ObjectMapper mapper) {
        this.client = enabled && !apiKey.isBlank() ? AnthropicOkHttpClient.builder().apiKey(apiKey).build() : null;
        this.model = model;
        this.mapper = mapper;
    }

    public boolean isEnabled() {
        return client != null;
    }

    public String model() {
        return model;
    }

    public Optional<Advice> advise(Trip trip, java.util.List<Scenario> scenarios) {
        if (client == null) {
            return Optional.empty();
        }
        try {
            String facts = mapper.writerWithDefaultPrettyPrinter()
                    .writeValueAsString(Map.of("trip", trip.title(), "scenarios", scenarios));
            var params = MessageCreateParams.builder()
                    .model(model)
                    .maxTokens(16000L)
                    .system(SYSTEM_PROMPT)
                    .addUserMessage("The first scenario is the one the traveller asked for.\n\n" + facts)
                    .outputConfig(AdviceJson.class)
                    .addBeta(AnthropicBeta.SERVER_SIDE_FALLBACK_2026_07_01) // retry on a fallback model if declined
                    .fallbacksDefault()
                    .build();
            return client.beta().messages().create(params).content().stream()
                    .flatMap(block -> block.text().stream())
                    .map(text -> text.text())
                    .findFirst()
                    .map(a -> new Advice("LLM", model, a.headline(), a.summary(), a.recommendation()));
        } catch (Exception e) {
            log.warn("LLM advice failed, falling back to rules: {}", e.toString());
            return Optional.empty();
        }
    }
}
