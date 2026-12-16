package com.example.hr.payroll;

import com.example.hr.access.EmployeeAccessPolicy;
import com.example.hr.common.BadRequestException;
import com.example.hr.common.ConflictException;
import com.example.hr.common.ResourceNotFoundException;
import com.example.hr.employee.Employee;
import com.example.hr.employee.EmployeeRepository;
import com.example.hr.payroll.PayrollDtos.CreateAdjustmentBody;
import com.example.hr.payroll.PayrollDtos.PayrollAdjustmentResponse;
import com.example.hr.security.CurrentEmployee;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * Manages variable monthly payroll adjustments (bonuses, allowances, deductions).
 * HR/ADMIN only. Mutations are refused once the payroll run for that month is FINALIZED.
 */
@Service
public class PayrollAdjustmentService {

    private final PayrollAdjustmentRepository adjustments;
    private final PayrollRunRepository runs;
    private final EmployeeRepository employees;
    private final EmployeeAccessPolicy policy;
    private final CurrentEmployee currentEmployee;
    private final Clock clock;

    PayrollAdjustmentService(PayrollAdjustmentRepository adjustments,
                             PayrollRunRepository runs,
                             EmployeeRepository employees,
                             EmployeeAccessPolicy policy,
                             CurrentEmployee currentEmployee,
                             Clock clock) {
        this.adjustments = adjustments;
        this.runs = runs;
        this.employees = employees;
        this.policy = policy;
        this.currentEmployee = currentEmployee;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public List<PayrollAdjustmentResponse> list(int year, int month, UUID employeeId) {
        policy.requireHrOrAdmin(currentEmployee.require(), "view payroll adjustments");
        validatePeriod(year, month);
        List<PayrollAdjustment> rows = employeeId == null
                ? adjustments.findByPeriod(year, month)
                : adjustments.findByPeriodAndEmployee(year, month, employeeId);
        return rows.stream().map(PayrollAdjustmentService::toResponse).toList();
    }

    @Transactional
    public PayrollAdjustmentResponse create(CreateAdjustmentBody body) {
        Employee actor = currentEmployee.require();
        policy.requireHrOrAdmin(actor, "create payroll adjustments");
        validatePeriod(body.year(), body.month());
        requireNotFinalized(body.year(), body.month());

        Employee employee = employees.findById(body.employeeId())
                .orElseThrow(() -> new ResourceNotFoundException("No employee with id " + body.employeeId()));
        if (body.amount() == null || body.amount().signum() <= 0) {
            throw new BadRequestException("amount must be greater than 0");
        }
        String reason = body.reason() == null ? "" : body.reason().trim();
        if (reason.isEmpty() || reason.length() > 400) {
            throw new BadRequestException("reason must be 1 to 400 characters");
        }

        PayrollAdjustment saved = adjustments.save(new PayrollAdjustment(
                employee, body.year(), body.month(), body.type(), body.amount(), reason, actor,
                Instant.now(clock)));
        return toResponse(saved);
    }

    @Transactional
    public void delete(UUID id) {
        policy.requireHrOrAdmin(currentEmployee.require(), "delete payroll adjustments");
        PayrollAdjustment adjustment = adjustments.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("No payroll adjustment with id " + id));
        requireNotFinalized(adjustment.getYear(), adjustment.getMonth());
        adjustments.delete(adjustment);
    }

    private void requireNotFinalized(int year, int month) {
        runs.findByYearAndMonth(year, month)
                .filter(run -> run.getStatus().isFinalized())
                .ifPresent(run -> {
                    throw new ConflictException(
                            "Payroll adjustments cannot be modified after the " + run.period()
                                    + " payroll run has been finalized");
                });
    }

    private static void validatePeriod(int year, int month) {
        if (year < 2000 || year > 2100) {
            throw new BadRequestException("year must be between 2000 and 2100");
        }
        if (month < 1 || month > 12) {
            throw new BadRequestException("month must be between 1 and 12");
        }
    }

    private static PayrollAdjustmentResponse toResponse(PayrollAdjustment a) {
        return new PayrollAdjustmentResponse(
                a.getId(),
                a.getEmployee().getId(),
                a.getEmployee().getEmployeeNumber(),
                a.getEmployee().getFullName(),
                a.getYear(),
                a.getMonth(),
                a.getType(),
                a.getAmount(),
                a.getReason(),
                a.getCreatedBy() == null ? null : a.getCreatedBy().getId(),
                a.getCreatedAt());
    }
}
