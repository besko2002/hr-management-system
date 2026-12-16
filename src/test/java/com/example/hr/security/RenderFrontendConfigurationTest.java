package com.example.hr.security;

import com.example.hr.AbstractIntegrationTest;
import org.junit.jupiter.api.Test;
import org.springframework.test.context.ActiveProfiles;

import java.util.UUID;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.forwardedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Verifies that Render SPA routes match UUID path segments and forward to {@code /index.html}
 * while API endpoints remain strictly authenticated.
 */
@ActiveProfiles("render")
class RenderFrontendConfigurationTest extends AbstractIntegrationTest {

    @Test
    void spaUuidRoutesForwardToIndexHtmlWithoutAuthentication() throws Exception {
        UUID employeeId = UUID.randomUUID();
        UUID runId = UUID.randomUUID();

        mvc.perform(get("/employees/" + employeeId))
                .andExpect(status().isOk())
                .andExpect(forwardedUrl("/index.html"));

        mvc.perform(get("/employees/" + employeeId + "/attendance"))
                .andExpect(status().isOk())
                .andExpect(forwardedUrl("/index.html"));

        mvc.perform(get("/payroll/" + runId))
                .andExpect(status().isOk())
                .andExpect(forwardedUrl("/index.html"));

        mvc.perform(get("/security-events"))
                .andExpect(status().isOk())
                .andExpect(forwardedUrl("/index.html"));
    }

    @Test
    void apiEndpointsStillRequireAuthenticationUnderRenderProfile() throws Exception {
        mvc.perform(get("/api/employees"))
                .andExpect(status().isUnauthorized());
    }
}
