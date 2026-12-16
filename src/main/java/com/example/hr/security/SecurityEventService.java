package com.example.hr.security;

import com.example.hr.access.EmployeeAccessPolicy;
import com.example.hr.employee.dto.PageResponse;
import com.example.hr.security.SecurityEvent.Type;
import jakarta.persistence.EntityManager;
import jakarta.persistence.criteria.Predicate;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

/**
 * Writes and queries security events: who signed in, who failed, which account was locked,
 * who signed out and which password was changed.
 *
 * <p>Writes execute in their own transaction ({@code REQUIRES_NEW}), so a failed sign-in is
 * recorded even though the sign-in itself rolls back (and even though the answer to the client
 * is the same for every failure mode).
 */
@Service
public class SecurityEventService {

    private final EntityManager entityManager;
    private final SecurityEventRepository repository;
    private final EmployeeAccessPolicy policy;
    private final CurrentEmployee currentEmployee;
    private final int maxPageSize;

    public SecurityEventService(EntityManager entityManager,
                                SecurityEventRepository repository,
                                EmployeeAccessPolicy policy,
                                CurrentEmployee currentEmployee,
                                @Value("${app.employees.max-page-size:100}") int maxPageSize) {
        this.entityManager = entityManager;
        this.repository = repository;
        this.policy = policy;
        this.currentEmployee = currentEmployee;
        this.maxPageSize = maxPageSize;
    }

    /**
     * @param type       what happened
     * @param email      the e-mail that was used
     * @param clientIp   the client address
     * @param employeeId the employee behind it, when there is one
     * @param detail     a short, non-secret description
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void record(Type type, String email, String clientIp, UUID employeeId, String detail) {
        entityManager.persist(new SecurityEvent(type, email, clientIp, employeeId, detail,
                Instant.now()));
    }

    /**
     * @param type     what happened
     * @param email    the e-mail that was used
     * @param clientIp the client address
     * @param detail   a short, non-secret description
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void record(Type type, String email, String clientIp, String detail) {
        record(type, email, clientIp, null, detail);
    }

    /**
     * Paginated, filterable security-event feed for HR/ADMIN security operations.
     *
     * @param type  optional event-type filter
     * @param actor optional actor filter matching email substring, detail substring, or exact employee UUID
     * @param page  zero-based page number
     * @param size  page size (clamped to {@code [1, maxPageSize]})
     */
    @Transactional(readOnly = true)
    public PageResponse<SecurityEventResponse> list(Type type, String actor, int page, int size) {
        policy.requireHrOrAdmin(currentEmployee.require(), "view security events");

        Specification<SecurityEvent> spec = (root, query, cb) -> {
            List<Predicate> predicates = new ArrayList<>();
            if (type != null) {
                predicates.add(cb.equal(root.get("type"), type));
            }
            if (actor != null && !actor.isBlank()) {
                String trimmed = actor.trim();
                String pattern = "%" + trimmed.toLowerCase(Locale.ROOT) + "%";
                Predicate byEmail = cb.like(cb.lower(root.get("email")), pattern);
                Predicate byDetail = cb.like(cb.lower(root.get("detail")), pattern);
                UUID parsedId = parseUuidOrNull(trimmed);
                if (parsedId != null) {
                    predicates.add(cb.or(byEmail, byDetail, cb.equal(root.get("employeeId"), parsedId)));
                } else {
                    predicates.add(cb.or(byEmail, byDetail));
                }
            }
            return cb.and(predicates.toArray(Predicate[]::new));
        };

        int resolvedSize = size < 1 ? 20 : Math.min(size, maxPageSize);
        PageRequest pageable = PageRequest.of(
                Math.max(page, 0),
                resolvedSize,
                Sort.by(Sort.Order.desc("occurredAt"), Sort.Order.desc("id")));
        Page<SecurityEvent> found = repository.findAll(spec, pageable);
        return PageResponse.of(found, SecurityEventResponse::of);
    }

    private static UUID parseUuidOrNull(String value) {
        try {
            return UUID.fromString(value);
        } catch (IllegalArgumentException ex) {
            return null;
        }
    }
}
