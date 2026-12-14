package com.chaitra.changeimpact.advisor;

import com.anthropic.client.AnthropicClient;
import com.anthropic.models.beta.AnthropicBeta;
import com.anthropic.models.beta.messages.MessageCreateParams;
import com.chaitra.changeimpact.config.LlmProperties;
import com.chaitra.changeimpact.engine.model.BookingImpact;
import com.chaitra.changeimpact.engine.model.ScenarioResult;
import com.fasterxml.jackson.annotation.JsonPropertyDescription;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Asks Claude to explain the engine's results and recommend an option. Claude does not compute the
 * ripple: it receives the deterministic numbers and reasons about trade-offs (holiday closures,
 * nights lost, fees) in plain language. Output is constrained to {@link AdvicePayload} via
 * structured outputs, so the response always parses.
 */
public class LlmImpactAdvisor implements ImpactAdvisor {

    public static final String SOURCE = "LLM";

    static final String SYSTEM_PROMPT = """
            You are a travel-change impact analyst. A traveller wants to make one small change to a trip, and \
            a deterministic engine has already worked out every knock-on effect: which bookings move, which \
            replacement slots were picked and why others were skipped, and what each change costs.

            Your job is to explain that ripple to the traveller and recommend one of the scenarios.
            - Use only the facts, times and amounts in the data. Never invent prices, availability or policies.
            - Lead with what the change breaks, then how it was fixed, then what it costs.
            - Call out seasonal effects (holiday closures, surcharges, reduced service) when the notes mention them.
            - Compare the scenarios on total extra cost, hotel nights gained or lost, and anything left unresolved.
            - Recommend exactly one scenario by its name and say why in one or two sentences.
            - Write plain, friendly sentences. Amounts in US dollars.
            """;

    private final AnthropicClient client;
    private final LlmProperties properties;
    private final ObjectMapper objectMapper;

    public LlmImpactAdvisor(AnthropicClient client, LlmProperties properties, ObjectMapper objectMapper) {
        this.client = client;
        this.properties = properties;
        this.objectMapper = objectMapper;
    }

    /** Shape Claude must answer in; the SDK derives the JSON schema from this record. */
    public record AdvicePayload(
            @JsonPropertyDescription("One sentence: what the change does to the trip overall")
            String headline,
            @JsonPropertyDescription("A short paragraph walking through each affected booking and how it was resolved")
            String summary,
            @JsonPropertyDescription("Which scenario to choose, by name, and why")
            String recommendation,
            @JsonPropertyDescription("3 to 6 short warnings or to-dos, such as deadlines, closures or bookings to confirm")
            List<String> watchOuts) {
    }

    @Override
    public Advice advise(AdviceContext context) {
        var params = MessageCreateParams.builder()
                .model(properties.model())
                .maxTokens(properties.maxTokens())
                .system(SYSTEM_PROMPT)
                .addUserMessage(userPrompt(context))
                .outputConfig(AdvicePayload.class)
                // If Claude declines, the API retries on a fallback model inside the same call.
                .addBeta(AnthropicBeta.SERVER_SIDE_FALLBACK_2026_07_01)
                .fallbacksDefault()
                .build();

        var response = client.beta().messages().create(params);
        AdvicePayload payload = response.content().stream()
                .flatMap(block -> block.text().stream())
                .map(text -> text.text())
                .findFirst()
                .orElseThrow(() -> new IllegalStateException(
                        "Claude returned no advice (stop reason: " + response.stopReason().map(Object::toString).orElse("unknown") + ")"));

        return new Advice(SOURCE, properties.model(), payload.headline(), payload.summary(),
                payload.recommendation(), payload.watchOuts(), null);
    }

    String userPrompt(AdviceContext context) {
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("trip", context.itinerary().title() + " (" + context.itinerary().destination() + ")");
        data.put("today", context.now().toLocalDate().toString());
        data.put("requestedChange", context.requestedChange());
        data.put("scenarios", context.scenarios().stream().map(this::slim).toList());
        try {
            return "Here is the engine's analysis as JSON. The first scenario is the one the traveller asked for.\n\n"
                    + objectMapper.writerWithDefaultPrettyPrinter().writeValueAsString(data);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Could not serialise the analysis for Claude", e);
        }
    }

    private Map<String, Object> slim(ScenarioResult s) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("name", s.name());
        m.put("description", s.description());
        m.put("totalExtraCost", s.totalExtraCost());
        m.put("totalChangeFees", s.totalChangeFees());
        m.put("totalPriceDifference", s.totalPriceDifference());
        m.put("hotelNightsChange", s.hotelNightsChange());
        m.put("unresolvedBookings", s.unresolvedCount());
        m.put("affected", s.impacts().stream().filter(BookingImpact::affected).map(i -> {
            Map<String, Object> b = new LinkedHashMap<>();
            b.put("booking", i.name());
            b.put("type", i.type());
            b.put("status", i.status());
            b.put("original", i.originalStart() + " to " + i.originalEnd());
            b.put("new", i.newStart() + " to " + i.newEnd());
            b.put("chosenOption", i.chosenOption());
            b.put("why", i.reasons());
            b.put("skippedOptions", i.rejectedOptions().stream().map(r -> r.label() + " @ " + r.start() + ": " + r.reason()).toList());
            b.put("totalCost", i.totalCost());
            b.put("costNotes", i.costNotes());
            return b;
        }).toList());
        m.put("unaffected", s.impacts().stream().filter(i -> !i.affected()).map(BookingImpact::name).toList());
        return m;
    }
}
