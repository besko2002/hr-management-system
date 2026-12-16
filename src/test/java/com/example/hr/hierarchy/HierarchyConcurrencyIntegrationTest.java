package com.example.hr.hierarchy;

import com.example.hr.AbstractIntegrationTest;
import com.example.hr.employee.Role;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;

/**
 * Verifies that canonical row locking in {@link HierarchyService#setManager} prevents
 * concurrent reciprocal manager assignments (A -> B racing with B -> A) from creating a cycle
 * or deadlocking.
 */
class HierarchyConcurrencyIntegrationTest extends AbstractIntegrationTest {

    @Test
    void concurrentReciprocalManagerAssignmentsNeverCreateACycle() throws Exception {
        String admin = adminToken();
        NewEmployee alice = createEmployee(admin, "Alice Concurrent", Role.EMPLOYEE, null);
        NewEmployee bob = createEmployee(admin, "Bob Concurrent", Role.EMPLOYEE, null);

        CountDownLatch ready = new CountDownLatch(2);
        CountDownLatch start = new CountDownLatch(1);
        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            Future<Integer> aToB = pool.submit(() -> runSetManager(admin, alice.id(), bob.id(), ready, start));
            Future<Integer> bToA = pool.submit(() -> runSetManager(admin, bob.id(), alice.id(), ready, start));

            assertThat(ready.await(5, TimeUnit.SECONDS)).isTrue();
            start.countDown();

            List<Integer> statuses = List.of(aToB.get(15, TimeUnit.SECONDS), bToA.get(15, TimeUnit.SECONDS));
            assertThat(statuses).containsExactlyInAnyOrder(200, 409);
        } finally {
            pool.shutdownNow();
        }

        UUID aliceManager = jdbc.queryForObject(
                "select manager_id from employees where id = ?", UUID.class, alice.id());
        UUID bobManager = jdbc.queryForObject(
                "select manager_id from employees where id = ?", UUID.class, bob.id());

        // Exactly one assignment succeeded; the two employees cannot point to each other.
        boolean aReportsToB = bob.id().equals(aliceManager) && bobManager == null;
        boolean bReportsToA = alice.id().equals(bobManager) && aliceManager == null;
        assertThat(aReportsToB ^ bReportsToA).isTrue();
    }

    private int runSetManager(String token, UUID employeeId, UUID managerId,
                              CountDownLatch ready, CountDownLatch start) throws Exception {
        ready.countDown();
        start.await(5, TimeUnit.SECONDS);
        return mvc.perform(put("/api/employees/" + employeeId + "/manager")
                        .header("Authorization", bearer(token))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(Map.of("managerId", managerId.toString()))))
                .andReturn().getResponse().getStatus();
    }
}
