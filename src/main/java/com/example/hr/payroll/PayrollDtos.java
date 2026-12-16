package com.example.hr.payroll;

import com.fasterxml.jackson.annotation.JsonInclude;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/** Request and response payloads of the payroll API. */
public final class PayrollDtos {

    private PayrollDtos() {
    }

    /** POST /api/payroll/runs */
    public record CreateRunBody(
            @NotNull @Min(2000) @Max(2100) Integer year,
            @NotNull @Min(1) @Max(12) Integer month) {
    }

    /** POST /api/payroll/adjustments */
    public record CreateAdjustmentBody(
            @NotNull UUID employeeId,
            @NotNull @Min(2000) @Max(2100) Integer year,
            @NotNull @Min(1) @Max(12) Integer month,
            @NotNull PayrollAdjustmentType type,
            @NotNull @DecimalMin(value = "0.01", message = "amount must be positive") BigDecimal amount,
            @NotBlank @Size(max = 400) String reason) {
    }

    public record PayrollAdjustmentResponse(
            UUID id,
            UUID employeeId,
            String employeeNumber,
            String employeeName,
            int year,
            int month,
            PayrollAdjustmentType type,
            BigDecimal amount,
            String reason,
            UUID createdById,
            Instant createdAt) {
    }

    public record PayrollRunResponse(
            UUID id,
            int year,
            int month,
            PayrollRunStatus status,
            int payslipCount,
            UUID createdById,
            Instant createdAt,
            UUID finalizedById,
            Instant finalizedAt) {
    }

    /** Company-level sums of one run; every figure is a BigDecimal at scale 2. */
    public record PayrollTotals(
            int employees,
            BigDecimal baseSalary,
            BigDecimal proratedBase,
            BigDecimal overtimePay,
            BigDecimal holidayPay,
            BigDecimal adjustmentAdditions,
            BigDecimal unpaidLeaveDeduction,
            BigDecimal absenceDeduction,
            BigDecimal adjustmentDeductions,
            BigDecimal grossEarnings,
            BigDecimal insurance,
            BigDecimal tax,
            BigDecimal netPay) {
    }

    /**
     * A payroll run with its totals. The payslips themselves are NOT part of this response:
     * a run over 20,000 employees would be tens of megabytes of JSON (and building that list
     * was what ran the API out of memory). They are served page by page through
     * {@code GET /api/payroll/runs/{runId}/payslips}.
     */
    public record PayrollRunDetailResponse(
            PayrollRunResponse run,
            PayrollTotals totals) {
    }

    /**
     * Every line item of one payslip, so the net can be re-derived by hand from the
     * response alone. Never returned to a manager — only to the employee themself (and
     * only once the run is FINALIZED) and to HR/ADMIN.
     */
    @JsonInclude(JsonInclude.Include.ALWAYS)
    public record PayslipResponse(
            UUID id,
            UUID runId,
            int year,
            int month,
            PayrollRunStatus runStatus,
            UUID employeeId,
            String employeeNumber,
            String employeeName,
            String jobTitle,
            String departmentName,
            LocalDate hireDate,
            LocalDate terminatedAt,

            BigDecimal baseSalary,
            int workingDaysInMonth,
            int payableWorkingDays,
            int unpaidLeaveDays,
            int absentDays,
            int lateMinutes,
            int overtimeMinutes,
            int holidayMinutes,

            BigDecimal dailyRate,
            BigDecimal hourlyRate,
            BigDecimal overtimeHours,
            BigDecimal holidayHours,

            BigDecimal proratedBase,
            BigDecimal overtimePay,
            BigDecimal holidayPay,
            BigDecimal adjustmentAdditions,
            BigDecimal unpaidLeaveDeduction,
            BigDecimal absenceDeduction,
            BigDecimal adjustmentDeductions,

            BigDecimal grossEarnings,
            BigDecimal insurableWage,
            BigDecimal insurance,
            BigDecimal personalExemption,
            BigDecimal taxableIncome,
            BigDecimal tax,
            BigDecimal netPay,
            boolean netFloored,
            String warning,

            List<TaxBracketCharge> taxBreakdown,
            List<PayrollAdjustmentItem> adjustments,
            PayrollRates ratesUsed,
            Instant createdAt) {
    }
}
