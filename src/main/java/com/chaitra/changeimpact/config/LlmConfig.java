package com.chaitra.changeimpact.config;

import com.anthropic.client.AnthropicClient;
import com.anthropic.client.okhttp.AnthropicOkHttpClient;
import com.chaitra.changeimpact.advisor.LlmImpactAdvisor;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Wires the Claude advisor only when {@code ANTHROPIC_API_KEY} is set and {@code impact.llm.enabled}
 * is true. Without a key no Claude beans exist and the rule-based advisor answers every request.
 */
@Configuration(proxyBeanMethods = false)
@ConditionalOnExpression("'${ANTHROPIC_API_KEY:}' != '' and ${impact.llm.enabled:true}")
public class LlmConfig {

    @Bean(destroyMethod = "close")
    AnthropicClient anthropicClient(LlmProperties properties) {
        return AnthropicOkHttpClient.builder()
                .fromEnv()
                .timeout(properties.timeout())
                .build();
    }

    @Bean
    LlmImpactAdvisor llmImpactAdvisor(AnthropicClient client, LlmProperties properties, ObjectMapper objectMapper) {
        return new LlmImpactAdvisor(client, properties, objectMapper);
    }
}
