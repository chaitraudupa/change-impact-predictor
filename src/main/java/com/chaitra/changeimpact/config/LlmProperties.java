package com.chaitra.changeimpact.config;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

import java.time.Duration;

/**
 * Claude settings under {@code impact.llm.*}. The API key is never configured here: the Anthropic
 * SDK reads {@code ANTHROPIC_API_KEY} from the environment.
 */
@Validated
@ConfigurationProperties(prefix = "impact.llm")
public record LlmProperties(
        boolean enabled,
        @NotBlank String model,
        @Min(1024) long maxTokens,
        Duration timeout) {

    public LlmProperties {
        if (timeout == null) {
            timeout = Duration.ofSeconds(90);
        }
    }
}
