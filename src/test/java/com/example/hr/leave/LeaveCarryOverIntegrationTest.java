package com.example.hr.leave;

import com.example.hr.AbstractIntegrationTest;
import com.example.hr.employee.Role;
import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;

import java.math.BigDecimal;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class LeaveCarryOverIntegrationTest extends AbstractIntegrationTest {

    @Test
    void yearEndCarryOverCapsUnusedAnnualDaysAndIsIdempotent() throws Exception {
        String admin = adminToken();
        NewEmployee staff = createEmployee(admin, "Carry Staff", Role.EMPLOYEE, null, null, "5000.00",
                "2023-01-10");
        String staffToken = login(staff.email(), staff.password());

        // Initialize 2024 balance (21 ANNUAL days) and consume 18 days via SQL so 3 remain,
        // and create a second employee who keeps all 21 days (capped at 5).
        NewEmployee saver = createEmployee(admin, "Saver Staff", Role.EMPLOYEE, null, null, "5000.00",
                "2023-01-10");
        String saverToken = login(saver.email(), saver.password());

        getAs(staffToken, "/api/leave/balances/me?year=2024").andExpect(status().isOk());
        getAs(saverToken, "/api/leave/balances/me?year=2024").andExpect(status().isOk());
        jdbc.update("""
                update leave_balances
                   set used_days = 18
                 where employee_id = ? and leave_type = 'ANNUAL' and balance_year = 2024
                """, staff.id());

        // Non-HR is forbidden.
        mvc.perform(post("/api/leaves/carry-over")
                        .header("Authorization", bearer(staffToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(Map.of(
                                "fromYear", 2024, "toYear", 2025, "maxCarryOverDays", new BigDecimal("5")))))
                .andExpect(status().isForbidden());

        // Invalid non-consecutive years rejected with 400.
        mvc.perform(post("/api/leaves/carry-over")
                        .header("Authorization", bearer(admin))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(Map.of(
                                "fromYear", 2024, "toYear", 2026, "maxCarryOverDays", new BigDecimal("5")))))
                .andExpect(status().isBadRequest());

        // Run carry-over 2024 -> 2025 with max 5 days.
        JsonNode summary = body(mvc.perform(post("/api/leaves/carry-over")
                        .header("Authorization", bearer(admin))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(Map.of(
                                "fromYear", 2024, "toYear", 2025, "maxCarryOverDays", new BigDecimal("5")))))
                .andExpect(status().isOk()));
        assertThat(summary.path("fromYear").asInt()).isEqualTo(2024);
        assertThat(summary.path("toYear").asInt()).isEqualTo(2025);
        assertThat(summary.path("maxCarryOverDays").asInt()).isEqualTo(5);
        assertThat(summary.path("employeesCarriedOver").asInt()).isGreaterThanOrEqualTo(2);

        JsonNode staff2025 = findAnnual(body(getAs(staffToken, "/api/leave/balances/me?year=2025")
                .andExpect(status().isOk())));
        assertThat(staff2025.path("carriedOverDays").asInt()).isEqualTo(3);
        assertThat(staff2025.path("remainingDays").asInt()).isEqualTo(21 + 3);

        JsonNode saver2025 = findAnnual(body(getAs(saverToken, "/api/leave/balances/me?year=2025")
                .andExpect(status().isOk())));
        assertThat(saver2025.path("carriedOverDays").asInt()).isEqualTo(5);
        assertThat(saver2025.path("remainingDays").asInt()).isEqualTo(21 + 5);

        // Running again is idempotent (no double-counting).
        mvc.perform(post("/api/leaves/carry-over")
                        .header("Authorization", bearer(admin))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(Map.of(
                                "fromYear", 2024, "toYear", 2025, "maxCarryOverDays", new BigDecimal("5")))))
                .andExpect(status().isOk());

        JsonNode saverAfterSecondRun = findAnnual(body(getAs(saverToken, "/api/leave/balances/me?year=2025")
                .andExpect(status().isOk())));
        assertThat(saverAfterSecondRun.path("carriedOverDays").asInt()).isEqualTo(5);
    }

    private static JsonNode findAnnual(JsonNode balances) {
        for (JsonNode row : balances) {
            if ("ANNUAL".equals(row.path("leaveType").asText())) {
                return row;
            }
        }
        throw new AssertionError("No ANNUAL balance found in " + balances);
    }
}
