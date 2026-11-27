package com.example.hr.audit;

import com.example.hr.employee.Role;
import com.example.hr.payroll.AbstractPayrollIntegrationTest;
import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * The payroll run is a business object, not only employee master data, and Envers records its
 * lifecycle: the DRAFT creation and the FINALIZED transition. This test pins the three facts the
 * README promises — <em>who</em> did it, <em>what state</em> resulted, and <em>when</em> — directly
 * on {@code payroll_runs_aud} and {@code revinfo}.
 */
class PayrollRunAuditIntegrationTest extends AbstractPayrollIntegrationTest {

    @Test
    void runCreationAndFinalizationCarryActorStateAndTimestamp() throws Exception {
        String admin = adminToken();
        NewEmployee hr = createEmployee(admin, "Aya Auditor", Role.HR, null);
        String hrToken = login(hr.email(), hr.password());
        createEmployee(hrToken, "Pia Payroll", Role.EMPLOYEE, null, null, REFERENCE_SALARY);

        JsonNode created = body(createRun(hrToken, 2025, 3).andExpect(status().isCreated()));
        UUID runId = UUID.fromString(created.path("run").path("id").asText());
        finalizeRun(hrToken, runId).andExpect(status().isOk());

        List<Map<String, Object>> revisions = jdbc.queryForList("""
                select r.changed_by, r.revtstmp, a.revtype, a.status, a.finalized_by, a.finalized_at
                  from payroll_runs_aud a
                  join revinfo r on r.rev = a.rev
                 where a.id = ?
                 order by a.rev
                """, runId);

        assertThat(revisions).hasSize(2);

        Map<String, Object> draft = revisions.get(0);
        assertThat(((Number) draft.get("revtype")).intValue()).isZero();
        assertThat(draft.get("status")).isEqualTo("DRAFT");
        assertThat(draft.get("changed_by")).isEqualTo(hr.email());
        assertThat(draft.get("finalized_by")).isNull();
        long draftTimestamp = ((Number) draft.get("revtstmp")).longValue();
        assertThat(draftTimestamp).isPositive();

        Map<String, Object> finalized = revisions.get(1);
        assertThat(((Number) finalized.get("revtype")).intValue()).isEqualTo(1);
        assertThat(finalized.get("status")).isEqualTo("FINALIZED");
        assertThat(finalized.get("changed_by")).isEqualTo(hr.email());
        assertThat(finalized.get("finalized_by")).isEqualTo(hr.id());
        assertThat(finalized.get("finalized_at")).isNotNull();
        long finalizedTimestamp = ((Number) finalized.get("revtstmp")).longValue();
        assertThat(finalizedTimestamp).isGreaterThanOrEqualTo(draftTimestamp);
    }
}
