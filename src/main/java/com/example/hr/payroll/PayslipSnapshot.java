package com.example.hr.payroll;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

import java.time.LocalDate;
import java.util.List;

/**
 * What is stored in the payslip's {@code snapshot} JSONB column: the period, the exact
 * configuration that produced the figures, the bracket-by-bracket tax breakdown and any
 * itemized variable adjustments applied to this payslip.
 *
 * <p>This is the reason a payslip is auditable years later — the rates and adjustments it was
 * computed with travel with it instead of being looked up again.
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record PayslipSnapshot(
        int year,
        int month,
        LocalDate periodStart,
        LocalDate periodEnd,
        PayrollRates rates,
        List<TaxBracketCharge> taxBreakdown,
        String calculationNotes,
        List<PayrollAdjustmentItem> adjustments) {

    public PayslipSnapshot {
        taxBreakdown = taxBreakdown == null ? List.of() : List.copyOf(taxBreakdown);
        adjustments = adjustments == null ? List.of() : List.copyOf(adjustments);
    }

    /** Backward-compatible constructor for snapshots without variable adjustments. */
    public PayslipSnapshot(int year, int month, LocalDate periodStart, LocalDate periodEnd,
                           PayrollRates rates, List<TaxBracketCharge> taxBreakdown,
                           String calculationNotes) {
        this(year, month, periodStart, periodEnd, rates, taxBreakdown, calculationNotes, List.of());
    }

    public static final String NOTES = """
            dailyRate = base / workingDaysInMonth; hourlyRate = dailyRate / workingHoursPerDay; \
            proratedBase = base for a full month, else round(base * payableWorkingDays / workingDaysInMonth); \
            overtimePay = overtimeHours * hourlyRate * overtimeMultiplier; \
            holidayPay = holidayHours * hourlyRate * holidayOvertimeMultiplier; \
            grossEarnings = proratedBase + overtimePay + holidayPay + adjustmentAdditions - unpaidLeaveDeduction - absenceDeduction - adjustmentDeductions; \
            insurance = clamp(base, minInsurable, maxInsurable) * employeeRate; \
            taxableIncome = max(0, grossEarnings - insurance - personalExemption); \
            tax = sum of marginal bracket charges, each rounded HALF_UP to 2 decimals; \
            netPay = max(0, grossEarnings - insurance - tax). Lateness is reported, never deducted. \
            Illustrative rates — not tax or legal advice.""";
}
