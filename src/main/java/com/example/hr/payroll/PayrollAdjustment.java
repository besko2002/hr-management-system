package com.example.hr.payroll;

import com.example.hr.employee.Employee;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import lombok.Getter;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "payroll_adjustments")
@Getter
public class PayrollAdjustment {

    @Id
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "employee_id", nullable = false, updatable = false)
    private Employee employee;

    @Column(name = "run_year", nullable = false, updatable = false)
    private int year;

    @Column(name = "run_month", nullable = false, updatable = false)
    private int month;

    @Enumerated(EnumType.STRING)
    @Column(name = "type", nullable = false, updatable = false, length = 20)
    private PayrollAdjustmentType type;

    @Column(name = "amount", nullable = false, precision = 12, scale = 2)
    private BigDecimal amount;

    @Column(name = "reason", nullable = false, length = 400)
    private String reason;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "created_by")
    private Employee createdBy;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    protected PayrollAdjustment() {
    }

    public PayrollAdjustment(Employee employee, int year, int month, PayrollAdjustmentType type,
                             BigDecimal amount, String reason, Employee createdBy, Instant createdAt) {
        this.id = UUID.randomUUID();
        this.employee = employee;
        this.year = year;
        this.month = month;
        this.type = type;
        this.amount = Money.scaled(amount);
        this.reason = reason;
        this.createdBy = createdBy;
        this.createdAt = createdAt;
    }

    public UUID employeeId() {
        return employee.getId();
    }

    public PayrollAdjustmentItem toItem() {
        return new PayrollAdjustmentItem(id, type, amount, reason);
    }
}
