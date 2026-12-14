package com.chaitra.changeimpact;

import com.chaitra.changeimpact.advisor.AdvisorRouter;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.web.servlet.MockMvc;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;

/** With a key present the Claude advisor is wired in (no request is sent to the API here). */
@SpringBootTest(properties = "ANTHROPIC_API_KEY=test-key-not-real")
@AutoConfigureMockMvc
class LlmWiringTests {

    @Autowired
    AdvisorRouter router;
    @Autowired
    MockMvc mvc;

    @Test
    void llmAdvisorIsActiveWhenAKeyIsConfigured() throws Exception {
        assertThat(router.llmEnabled()).isTrue();
        mvc.perform(get("/api/ai/status"))
                .andExpect(jsonPath("$.mode").value("LLM"))
                .andExpect(jsonPath("$.model").value("claude-opus-5-5"));
    }
}
