package com.example.hr.payroll;

import java.math.BigDecimal;
import java.util.UUID;

/** Immutable adjustment line item captured inside a payslip snapshot and calculation input. */
public record PayrollAdjustmentItem(
        UUID id,
        PayrollAdjustmentType type,
        BigDecimal amount,
        String reason) {

    public PayrollAdjustmentItem {
        if (type == null) {
            throw new IllegalArgumentException("adjustment type is required");
        }
        if (amount == null || amount.signum() <= 0) {
            throw new IllegalArgumentException("adjustment amount must be positive");
        }
        amount = Money.scaled(amount);
    }
}
