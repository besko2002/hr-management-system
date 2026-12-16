package com.example.hr.payroll;

public enum PayrollAdjustmentType {
    BONUS,
    ALLOWANCE,
    DEDUCTION;

    public boolean isAddition() {
        return this != DEDUCTION;
    }
}
