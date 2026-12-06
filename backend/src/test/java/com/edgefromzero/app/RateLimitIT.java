package com.edgefromzero.app;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.edgefromzero.testsupport.PostgresTestBase;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.web.servlet.MockMvc;

@SpringBootTest(
        properties = {
            "management.server.port=",
            "platform.ratelimit.burst=3",
            "platform.ratelimit.per-second=0.01",
            "platform.proxy.trusted-header=CF-Connecting-IP"
        })
@AutoConfigureMockMvc
class RateLimitIT extends PostgresTestBase {

    @Autowired
    private MockMvc mvc;

    @Test
    void request_overTheIpBudget_isRefusedWithRetryAfterAndOtherIpsStillPass() throws Exception {
        for (var i = 0; i < 3; i++) {
            mvc.perform(get("/api/v1/public/none").header("CF-Connecting-IP", "198.51.100.10"))
                    .andExpect(status().isNotFound());
        }

        mvc.perform(get("/api/v1/public/none").header("CF-Connecting-IP", "198.51.100.10"))
                .andExpect(status().isTooManyRequests())
                .andExpect(header().exists("Retry-After"))
                .andExpect(jsonPath("$.code").value("RATE_LIMITED"));
        mvc.perform(get("/api/v1/public/none").header("CF-Connecting-IP", "198.51.100.11"))
                .andExpect(status().isNotFound());
    }

    @Test
    void probes_areNeverCounted() throws Exception {
        for (var i = 0; i < 10; i++) {
            mvc.perform(get("/livez").header("CF-Connecting-IP", "198.51.100.20"))
                    .andExpect(status().isOk());
        }
    }
}
