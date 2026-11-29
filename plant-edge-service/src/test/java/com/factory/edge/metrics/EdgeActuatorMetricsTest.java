package com.factory.edge.metrics;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;

@SpringBootTest(properties = {"app.scheduling.enabled=false", "app.edge.heartbeat-enabled=false"})
@AutoConfigureMockMvc
@TestPropertySource(properties = {"app.opcua.endpoint-url=opc.tcp://127.0.0.1:1"})
@Tag("SF-M45-03")
class EdgeActuatorMetricsTest {

    @Autowired
    private MockMvc mockMvc;

    @Test
    void prometheusEndpointExposesBufferMetrics() throws Exception {
        mockMvc.perform(get("/actuator/prometheus"))
                .andExpect(status().isOk())
                .andExpect(result ->
                        org.assertj.core.api.Assertions.assertThat(
                                        result.getResponse().getContentAsString())
                                .contains("edge_buffer_depth"));
    }
}