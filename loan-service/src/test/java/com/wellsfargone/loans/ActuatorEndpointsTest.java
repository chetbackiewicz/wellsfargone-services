package com.wellsfargone.loans;

import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import io.micrometer.core.instrument.MeterRegistry;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.web.servlet.MockMvc;

@SpringBootTest
@AutoConfigureMockMvc
class ActuatorEndpointsTest {

    @Autowired private MockMvc mockMvc;

    @Autowired private MeterRegistry meterRegistry;

    @Test
    void healthIsServed() throws Exception {
        mockMvc.perform(get("/actuator/health"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("UP"));
        mockMvc.perform(get("/actuator/health/liveness")).andExpect(status().isOk());
        mockMvc.perform(get("/actuator/health/readiness")).andExpect(status().isOk());
    }

    @Test
    void healthBodiesKeepTheirFieldOrder() throws Exception {
        mockMvc.perform(get("/actuator/health"))
                .andExpect(
                        content()
                                .string(
                                        "{\"status\":\"UP\",\"groups\":[\"liveness\",\"readiness\"]}"));
        mockMvc.perform(get("/actuator/health/liveness"))
                .andExpect(content().string("{\"status\":\"UP\"}"));
        mockMvc.perform(get("/actuator/health/readiness"))
                .andExpect(content().string("{\"status\":\"UP\"}"));
    }

    @Test
    void metricsAreRecordedButNotServedOverHttp() throws Exception {
        assertNotNull(meterRegistry.find("jvm.memory.used").gauge());
        mockMvc.perform(get("/actuator/metrics")).andExpect(status().isNotFound());
        mockMvc.perform(get("/actuator/env")).andExpect(status().isNotFound());
    }
}
