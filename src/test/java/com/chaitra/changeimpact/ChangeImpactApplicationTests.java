package com.chaitra.changeimpact;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import java.time.Clock;
import java.time.ZoneId;

import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Full stack: real JSON data, real engine, rule-based advisor (Claude is disabled in tests). */
@SpringBootTest(properties = "impact.llm.enabled=false")
@AutoConfigureMockMvc
class ChangeImpactApplicationTests {

    @TestConfiguration
    static class FixedClock {
        @Bean
        @Primary
        Clock fixedClock() {
            return Clock.fixed(TestData.NOW.atZone(ZoneId.systemDefault()).toInstant(), ZoneId.systemDefault());
        }
    }

    @Autowired
    MockMvc mvc;

    @Test
    void leavingOnDec25InsteadOfDec24() throws Exception {
        mvc.perform(post("/api/impact").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"itineraryId\":\"nyc-holiday-2026\",\"changeType\":\"DELAY_DEPARTURE\",\"days\":1}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.requestedChange").value("Leave Fri Dec 25 instead of Thu Dec 24, fly home Wed Dec 30 (as planned)."))
                .andExpect(jsonPath("$.requested.affectedCount").value(5))
                .andExpect(jsonPath("$.requested.totalExtraCost").value(180.0))
                .andExpect(jsonPath("$.alternatives", hasSize(1)))
                .andExpect(jsonPath("$.alternatives[0].totalExtraCost").value(844.0))
                .andExpect(jsonPath("$.advice.source").value("RULE_BASED"));
    }

    @Test
    void listsTheSampleItinerary() throws Exception {
        mvc.perform(get("/api/itineraries"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].id").value("nyc-holiday-2026"))
                .andExpect(jsonPath("$[0].bookings").value(9));
        mvc.perform(get("/api/itineraries/nyc-holiday-2026"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.dependencies", hasSize(12)));
    }
}
