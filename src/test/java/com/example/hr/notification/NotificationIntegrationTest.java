package com.example.hr.notification;

import com.example.hr.employee.Role;
import com.example.hr.leave.LeaveType;
import com.example.hr.leave.WorkingDayCalculator;
import com.example.hr.payroll.AbstractPayrollIntegrationTest;
import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class NotificationIntegrationTest extends AbstractPayrollIntegrationTest {

    private static final WorkingDayCalculator CALENDAR =
            new WorkingDayCalculator(Set.of(DayOfWeek.FRIDAY, DayOfWeek.SATURDAY));

    @Test
    void leaveSubmissionApprovalRejectionAndReadEndpointsWorkEndToEnd() throws Exception {
        String admin = adminToken();
        NewEmployee manager = createEmployee(admin, "Notif Manager", Role.EMPLOYEE, null, null, "9000.00");
        NewEmployee staff = createEmployee(admin, "Notif Staff", Role.EMPLOYEE, manager.id(), null, "5000.00");
        String managerToken = login(manager.email(), manager.password());
        String staffToken = login(staff.email(), staff.password());

        // 1. Staff submits leave -> manager receives LEAVE_SUBMITTED notification.
        LocalDate start = CALENDAR.nextWorkingDay(LocalDate.now().plusMonths(1).withDayOfMonth(1), List.of());
        LocalDate end = CALENDAR.endDateFor(start, 2, List.of());
        JsonNode created = body(mvc.perform(post("/api/leave/requests")
                        .header("Authorization", bearer(staffToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(Map.of(
                                "type", LeaveType.ANNUAL.name(),
                                "startDate", start.toString(),
                                "endDate", end.toString(),
                                "reason", "Rest"))))
                .andExpect(status().isCreated()));
        UUID requestId = UUID.fromString(created.path("id").asText());

        JsonNode mgrUnread = body(getAs(managerToken, "/api/notifications/unread-count")
                .andExpect(status().isOk()));
        assertThat(mgrUnread.path("unreadCount").asLong()).isEqualTo(1);

        JsonNode mgrList = body(getAs(managerToken, "/api/notifications").andExpect(status().isOk()));
        assertThat(mgrList.path("content")).hasSize(1);
        JsonNode mgrNotif = mgrList.path("content").get(0);
        assertThat(mgrNotif.path("type").asText()).isEqualTo("LEAVE_SUBMITTED");
        UUID mgrNotifId = UUID.fromString(mgrNotif.path("id").asText());

        // Cross-user isolation: staff cannot mark manager's notification read (404).
        mvc.perform(patch("/api/notifications/" + mgrNotifId + "/read")
                        .header("Authorization", bearer(staffToken)))
                .andExpect(status().isNotFound());

        // Manager marks it read -> unread count drops to 0.
        JsonNode marked = body(mvc.perform(patch("/api/notifications/" + mgrNotifId + "/read")
                        .header("Authorization", bearer(managerToken)))
                .andExpect(status().isOk()));
        assertThat(marked.path("readAt").isNull()).isFalse();
        assertThat(body(getAs(managerToken, "/api/notifications/unread-count")
                .andExpect(status().isOk())).path("unreadCount").asLong()).isZero();

        // 2. Manager approves -> staff receives LEAVE_APPROVED notification.
        mvc.perform(post("/api/leave/requests/" + requestId + "/approve")
                        .header("Authorization", bearer(managerToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"decisionNote\":\"Enjoy\"}"))
                .andExpect(status().isOk());

        // 3. Staff submits a second request and manager rejects -> staff receives LEAVE_REJECTED.
        LocalDate start2 = CALENDAR.nextWorkingDay(end.plusDays(1), List.of());
        LocalDate end2 = CALENDAR.endDateFor(start2, 1, List.of());
        JsonNode created2 = body(mvc.perform(post("/api/leave/requests")
                        .header("Authorization", bearer(staffToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(Map.of(
                                "type", LeaveType.ANNUAL.name(),
                                "startDate", start2.toString(),
                                "endDate", end2.toString()))))
                .andExpect(status().isCreated()));
        UUID requestId2 = UUID.fromString(created2.path("id").asText());

        mvc.perform(post("/api/leave/requests/" + requestId2 + "/reject")
                        .header("Authorization", bearer(managerToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"decisionNote\":\"Release week\"}"))
                .andExpect(status().isOk());

        JsonNode staffList = body(getAs(staffToken, "/api/notifications").andExpect(status().isOk()));
        assertThat(staffList.path("totalElements").asLong()).isEqualTo(2);
        assertThat(staffList.path("content").get(0).path("type").asText()).isEqualTo("LEAVE_REJECTED");
        assertThat(staffList.path("content").get(1).path("type").asText()).isEqualTo("LEAVE_APPROVED");

        // Mark all read clears every unread notification for staff.
        JsonNode readAll = body(mvc.perform(patch("/api/notifications/read-all")
                        .header("Authorization", bearer(staffToken)))
                .andExpect(status().isOk()));
        assertThat(readAll.path("updatedCount").asInt()).isEqualTo(2);
        assertThat(body(getAs(staffToken, "/api/notifications/unread-count")
                .andExpect(status().isOk())).path("unreadCount").asLong()).isZero();
    }

    @Test
    void payrollFinalizationAndPasswordResetEmitNotificationsAndSseStreamStarts() throws Exception {
        String admin = adminToken();
        NewEmployee hr = createEmployee(admin, "Notif HR", Role.HR, null);
        String hrToken = login(hr.email(), hr.password());
        NewEmployee staff = createEmployee(hrToken, "Pay Notif Staff", Role.EMPLOYEE, null, null,
                REFERENCE_SALARY);
        String staffToken = login(staff.email(), staff.password());

        // Payroll run finalized -> staff receives PAYROLL_FINALIZED notification.
        buildReferenceMarch(hrToken, staff.id());
        JsonNode run = createRunOk(hrToken, MONTH_YEAR, MONTH);
        finalizeRun(hrToken, runIdOf(run)).andExpect(status().isOk());

        JsonNode afterPayroll = body(getAs(staffToken, "/api/notifications").andExpect(status().isOk()));
        assertThat(afterPayroll.path("content")).anySatisfy(n ->
                assertThat(n.path("type").asText()).isEqualTo("PAYROLL_FINALIZED"));

        // SSE stream starts asynchronously with text/event-stream.
        mvc.perform(get("/api/notifications/stream").header("Authorization", bearer(staffToken)))
                .andExpect(request().asyncStarted());

        // HR resets staff password -> staff gets PASSWORD_RESET notification (never containing temp password).
        JsonNode resetResp = body(mvc.perform(post("/api/employees/" + staff.id() + "/reset-password")
                        .header("Authorization", bearer(hrToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(Map.of("reason", "Account recovery"))))
                .andExpect(status().isOk()));
        String tempPassword = resetResp.path("temporaryPassword").asText();

        String resetMessage = jdbc.queryForObject(
                "select message from notifications where recipient_id = ? and type = 'PASSWORD_RESET'",
                String.class, staff.id());
        assertThat(resetMessage).isNotBlank().doesNotContain(tempPassword);
    }
}
