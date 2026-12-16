package com.example.hr.payroll;

import java.math.BigDecimal;
import java.util.List;

/**
 * The complete input of one payslip: the employee's monthly gross base, the calendar
 * counts, the attendance aggregates, variable adjustments and the rates in force. Immutable,
 * DB-free and clock-free, which is what lets {@link PayrollCalculator} be unit-tested against
 * hand-computed figures.
 */
public record PayrollInput(
        BigDecimal baseSalary,
        int workingDaysInMonth,
        int payableWorkingDays,
        int unpaidLeaveDays,
        int absentDays,
        int lateMinutes,
        int overtimeMinutes,
        int holidayMinutes,
        PayrollRates rates,
        List<PayrollAdjustmentItem> adjustments) {

    public PayrollInput {
        if (baseSalary == null || baseSalary.signum() < 0) {
            throw new IllegalArgumentException("baseSalary must be present and >= 0");
        }
        if (rates == null) {
            throw new IllegalArgumentException("rates are required");
        }
        if (workingDaysInMonth < 0 || payableWorkingDays < 0) {
            throw new IllegalArgumentException("day counts must be >= 0");
        }
        if (payableWorkingDays > workingDaysInMonth) {
            throw new IllegalArgumentException("payableWorkingDays (" + payableWorkingDays
                    + ") cannot exceed workingDaysInMonth (" + workingDaysInMonth + ")");
        }
        if (unpaidLeaveDays < 0 || absentDays < 0 || lateMinutes < 0 || overtimeMinutes < 0
                || holidayMinutes < 0) {
            throw new IllegalArgumentException("day and minute counts must be >= 0");
        }
        baseSalary = Money.scaled(baseSalary);
        adjustments = adjustments == null ? List.of() : List.copyOf(adjustments);
    }

    /** Backward-compatible constructor with no variable payroll adjustments. */
    public PayrollInput(
            BigDecimal baseSalary,
            int workingDaysInMonth,
            int payableWorkingDays,
            int unpaidLeaveDays,
            int absentDays,
            int lateMinutes,
            int overtimeMinutes,
            int holidayMinutes,
            PayrollRates rates) {
        this(baseSalary, workingDaysInMonth, payableWorkingDays, unpaidLeaveDays, absentDays,
                lateMinutes, overtimeMinutes, holidayMinutes, rates, List.of());
    }

    /** A plain full month with no attendance or variable adjustments at all. */
    public static PayrollInput plainMonth(BigDecimal baseSalary, int workingDaysInMonth,
                                          PayrollRates rates) {
        return new PayrollInput(baseSalary, workingDaysInMonth, workingDaysInMonth, 0, 0, 0, 0, 0,
                rates, List.of());
    }
}
