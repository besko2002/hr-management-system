package com.example.hr.report;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

public final class ReportDtos {

    private ReportDtos() {
    }

    public record HeadcountRow(String department, String status, long count) {
    }

    public record LeaveSummaryRow(
            String department,
            String leaveType,
            int usedDays,
            int pendingDays,
            int remainingDays) {
    }

    public record PayrollSummaryRow(
            int month,
            BigDecimal grossEarnings,
            BigDecimal insurance,
            BigDecimal tax,
            BigDecimal netPay,
            long payslipCount) {
    }

    public record AttendanceSummaryRow(
            String department,
            long lateDays,
            long absentDays,
            long overtimeMinutes) {
    }

    /** A single employee flagged as a statistical outlier within their department. */
    public record AnomalyFlag(
            UUID employeeId,
            String employeeNumber,
            String employeeName,
            String department,
            String metric,
            double value,
            double departmentMean,
            double departmentStdDev,
            double zScore,
            String severity) {
    }

    /** Department-level baseline distribution for overtime and absences. */
    public record DepartmentAnomalySummary(
            String department,
            int employeeCount,
            double meanOvertimeMinutes,
            double stdDevOvertimeMinutes,
            double meanAbsentDays,
            double stdDevAbsentDays,
            int anomalyCount) {
    }

    /** Monthly statistical anomaly report (z-score analysis per department). */
    public record AnomalyReportResponse(
            int year,
            int month,
            double zScoreThreshold,
            List<DepartmentAnomalySummary> departments,
            List<AnomalyFlag> anomalies) {
    }
}
