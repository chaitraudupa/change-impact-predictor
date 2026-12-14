package com.chaitra.changeimpact;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Full stack: real JSON data, real service, no API key so the rules explain. */
@SpringBootTest(properties = "impact.llm.enabled=false")
@AutoConfigureMockMvc
class ImpactControllerTest {

    @Autowired
    MockMvc mvc;

    @Test
    void returnsTheTrip() throws Exception {
        mvc.perform(get("/api/trips/nyc-holiday-2026"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.title").value("Christmas in New York"))
                .andExpect(jsonPath("$.bookings.length()").value(9));
    }

    @Test
    void predictsTheImpactOfLeavingADayLater() throws Exception {
        mvc.perform(post("/api/impact").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"tripId\":\"nyc-holiday-2026\",\"departureShiftDays\":1,\"returnShiftDays\":0}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.requested.affected").value(5))
                .andExpect(jsonPath("$.alternatives[0].name").value("Shift the whole trip"))
                .andExpect(jsonPath("$.advice.source").value("RULES"));
    }

    @Test
    void rejectsAnInvalidRequest() throws Exception {
        mvc.perform(post("/api/impact").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"tripId\":\"\",\"departureShiftDays\":30,\"returnShiftDays\":0}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.title").value("Bad Request"));
    }

    @Test
    void unknownTripIs404() throws Exception {
        mvc.perform(get("/api/trips/nope"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.detail").value("No trip with id 'nope'"));
    }

    @Test
    void reportsRuleBasedModeWithoutAKey() throws Exception {
        mvc.perform(get("/api/ai")).andExpect(jsonPath("$.mode").value("RULES"));
    }
}
