package com.chaitra.changeimpact.web;

import com.chaitra.changeimpact.advisor.Advice;
import com.chaitra.changeimpact.advisor.AdvisorRouter;
import com.chaitra.changeimpact.config.LlmProperties;
import com.chaitra.changeimpact.domain.ChangeType;
import com.chaitra.changeimpact.engine.model.ScenarioResult;
import com.chaitra.changeimpact.service.ImpactService;
import com.chaitra.changeimpact.service.ItineraryNotFoundException;
import com.chaitra.changeimpact.web.dto.ChangeRequest;
import com.chaitra.changeimpact.web.dto.ImpactReport;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(ImpactController.class)
@EnableConfigurationProperties(LlmProperties.class)
class ImpactControllerTest {

    @Autowired
    MockMvc mvc;
    @MockitoBean
    ImpactService service;
    @MockitoBean
    AdvisorRouter advisor;

    @Test
    void returnsTheImpactReport() throws Exception {
        ScenarioResult scenario = new ScenarioResult("Leave later", "Leave Fri Dec 25 instead of Thu Dec 24",
                ChangeType.DELAY_DEPARTURE, 1, List.of(), 5, 0, 2, -1,
                new BigDecimal("429"), new BigDecimal("-249"), new BigDecimal("180"));
        ImpactReport report = new ImpactReport("nyc", ChangeType.DELAY_DEPARTURE, 1, scenario.description(), scenario,
                List.of(), new Advice("RULE_BASED", null, "h", "s", "r", List.of(), null), LocalDateTime.of(2026, 12, 14, 9, 0));
        when(service.analyze(any(ChangeRequest.class))).thenReturn(report);

        mvc.perform(post("/api/impact").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"itineraryId\":\"nyc\",\"changeType\":\"DELAY_DEPARTURE\",\"days\":1}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.requested.totalExtraCost").value(180))
                .andExpect(jsonPath("$.requested.hotelNightsChange").value(-1))
                .andExpect(jsonPath("$.advice.source").value("RULE_BASED"))
                .andExpect(jsonPath("$.generatedAt").value("2026-12-14T09:00:00"));
    }

    @Test
    void rejectsInvalidRequestsWithFieldErrors() throws Exception {
        mvc.perform(post("/api/impact").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"itineraryId\":\"\",\"changeType\":\"DELAY_DEPARTURE\",\"days\":30}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.title").value("Invalid change request"))
                .andExpect(jsonPath("$.errors.itineraryId").exists())
                .andExpect(jsonPath("$.errors.days").exists());
    }

    @Test
    void rejectsUnknownChangeTypes() throws Exception {
        mvc.perform(post("/api/impact").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"itineraryId\":\"nyc\",\"changeType\":\"TELEPORT\",\"days\":1}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void unknownItineraryIs404() throws Exception {
        when(service.analyze(any(ChangeRequest.class))).thenThrow(new ItineraryNotFoundException("nope"));

        mvc.perform(post("/api/impact").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"itineraryId\":\"nope\",\"changeType\":\"DELAY_DEPARTURE\",\"days\":1}"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.title").value("Itinerary not found"));
    }

    @Test
    void reportsRuleBasedModeWithoutAKey() throws Exception {
        when(advisor.llmEnabled()).thenReturn(false);

        mvc.perform(get("/api/ai/status"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.mode").value("RULE_BASED"));
    }
}
