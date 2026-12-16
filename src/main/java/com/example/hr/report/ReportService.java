package com.example.hr.report;

import com.example.hr.access.EmployeeAccessPolicy;
import com.example.hr.attendance.AttendanceDeriver;
import com.example.hr.attendance.AttendanceStatus;
import com.example.hr.attendance.DailyAttendance;
import com.example.hr.common.BadRequestException;
import com.example.hr.department.Department;
import com.example.hr.employee.Employee;
import com.example.hr.employee.EmployeeRepository;
import com.example.hr.security.CurrentEmployee;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@Service
public class ReportService {

    private static final String UNASSIGNED = "Unassigned";

    private final ReportRepository reports;
    private final EmployeeRepository employees;
    private final AttendanceDeriver attendance;
    private final EmployeeAccessPolicy policy;
    private final CurrentEmployee currentEmployee;

    ReportService(ReportRepository reports, EmployeeRepository employees, AttendanceDeriver attendance,
                  EmployeeAccessPolicy policy, CurrentEmployee currentEmployee) {
        this.reports = reports;
        this.employees = employees;
        this.attendance = attendance;
        this.policy = policy;
        this.currentEmployee = currentEmployee;
    }

    @Transactional(readOnly = true)
    public List<ReportDtos.HeadcountRow> headcount() {
        requireHr();
        return reports.headcount();
    }

    @Transactional(readOnly = true)
    public List<ReportDtos.LeaveSummaryRow> leaveSummary(Integer year) {
        requireHr();
        return reports.leaveSummary(requireYear(year));
    }

    @Transactional(readOnly = true)
    public List<ReportDtos.PayrollSummaryRow> payrollSummary(Integer year) {
        requireHr();
        return reports.payrollSummary(requireYear(year));
    }

    /**
     * Late / absent / overtime per department for one calendar month. Derivation reuses
     * {@link AttendanceDeriver} (same rules as the attendance module) and only department
     * totals leave this method — never the full day list.
     */
    @Transactional(readOnly = true)
    public List<ReportDtos.AttendanceSummaryRow> attendanceSummary(Integer year, Integer month) {
        requireHr();
        int y = requireYear(year);
        if (month == null || month < 1 || month > 12) {
            throw new BadRequestException("month must be between 1 and 12");
        }
        YearMonth period = YearMonth.of(y, month);
        LocalDate from = period.atDay(1);
        LocalDate to = period.atEndOfMonth();

        List<Employee> all = employees.findRelevantForPeriodWithDepartment(from, to);
        Map<UUID, List<DailyAttendance>> byEmployee = attendance.deriveAll(all, from, to);

        Map<String, long[]> totals = new LinkedHashMap<>();
        for (Employee employee : all) {
            String department = departmentName(employee.getDepartment());
            long[] bucket = totals.computeIfAbsent(department, key -> new long[3]);
            for (DailyAttendance day : byEmployee.getOrDefault(employee.getId(), List.of())) {
                if (day.status() == AttendanceStatus.LATE) {
                    bucket[0]++;
                } else if (day.status() == AttendanceStatus.ABSENT) {
                    bucket[1]++;
                }
                bucket[2] += day.overtimeMinutes();
            }
        }

        List<ReportDtos.AttendanceSummaryRow> rows = new ArrayList<>();
        for (Map.Entry<String, long[]> entry : totals.entrySet()) {
            long[] v = entry.getValue();
            rows.add(new ReportDtos.AttendanceSummaryRow(entry.getKey(), v[0], v[1], v[2]));
        }
        rows.sort(Comparator.comparing(ReportDtos.AttendanceSummaryRow::department));
        return rows;
    }

    /**
     * Executive analytics anomaly detection: computes department-level population mean and
     * standard deviation of monthly overtime minutes and absent days, then flags employees whose
     * z-score meets or exceeds {@code threshold} (default 2.0).
     */
    @Transactional(readOnly = true)
    public ReportDtos.AnomalyReportResponse anomalies(Integer year, Integer month, Double threshold) {
        requireHr();
        int y = requireYear(year);
        if (month == null || month < 1 || month > 12) {
            throw new BadRequestException("month must be between 1 and 12");
        }
        double zThreshold = threshold == null ? 2.0 : threshold;
        if (Double.isNaN(zThreshold) || zThreshold <= 0.0 || zThreshold > 10.0) {
            throw new BadRequestException("threshold must be between 0 (exclusive) and 10");
        }

        YearMonth period = YearMonth.of(y, month);
        LocalDate from = period.atDay(1);
        LocalDate to = period.atEndOfMonth();

        List<Employee> all = employees.findRelevantForPeriodWithDepartment(from, to);
        Map<UUID, List<DailyAttendance>> byEmployee = attendance.deriveAll(all, from, to);

        record EmployeeMetric(Employee employee, long overtimeMinutes, long absentDays) { }

        Map<String, List<EmployeeMetric>> byDepartment = new LinkedHashMap<>();
        for (Employee employee : all) {
            long overtime = 0;
            long absent = 0;
            for (DailyAttendance day : byEmployee.getOrDefault(employee.getId(), List.of())) {
                overtime += day.overtimeMinutes();
                if (day.status() == AttendanceStatus.ABSENT) {
                    absent++;
                }
            }
            byDepartment.computeIfAbsent(departmentName(employee.getDepartment()), key -> new ArrayList<>())
                    .add(new EmployeeMetric(employee, overtime, absent));
        }

        List<ReportDtos.DepartmentAnomalySummary> deptSummaries = new ArrayList<>();
        List<ReportDtos.AnomalyFlag> flags = new ArrayList<>();

        for (Map.Entry<String, List<EmployeeMetric>> entry : byDepartment.entrySet()) {
            String dept = entry.getKey();
            List<EmployeeMetric> members = entry.getValue();
            int n = members.size();

            double[] overtimes = members.stream().mapToDouble(EmployeeMetric::overtimeMinutes).toArray();
            double[] absences = members.stream().mapToDouble(EmployeeMetric::absentDays).toArray();

            double meanOt = mean(overtimes);
            double stdOt = stdDev(overtimes, meanOt);
            double meanAbs = mean(absences);
            double stdAbs = stdDev(absences, meanAbs);

            int deptAnomalies = 0;
            if (n >= 2) {
                for (EmployeeMetric member : members) {
                    if (stdOt > 0.0) {
                        double z = (member.overtimeMinutes() - meanOt) / stdOt;
                        if (z >= zThreshold) {
                            deptAnomalies++;
                            flags.add(new ReportDtos.AnomalyFlag(
                                    member.employee().getId(),
                                    member.employee().getEmployeeNumber(),
                                    member.employee().getFullName(),
                                    dept,
                                    "OVERTIME_MINUTES",
                                    member.overtimeMinutes(),
                                    round2(meanOt),
                                    round2(stdOt),
                                    round2(z),
                                    severityOf(z)));
                        }
                    }
                    if (stdAbs > 0.0) {
                        double z = (member.absentDays() - meanAbs) / stdAbs;
                        if (z >= zThreshold) {
                            deptAnomalies++;
                            flags.add(new ReportDtos.AnomalyFlag(
                                    member.employee().getId(),
                                    member.employee().getEmployeeNumber(),
                                    member.employee().getFullName(),
                                    dept,
                                    "ABSENT_DAYS",
                                    member.absentDays(),
                                    round2(meanAbs),
                                    round2(stdAbs),
                                    round2(z),
                                    severityOf(z)));
                        }
                    }
                }
            }

            deptSummaries.add(new ReportDtos.DepartmentAnomalySummary(
                    dept, n, round2(meanOt), round2(stdOt), round2(meanAbs), round2(stdAbs), deptAnomalies));
        }

        deptSummaries.sort(Comparator.comparing(ReportDtos.DepartmentAnomalySummary::department));
        flags.sort(Comparator.comparingDouble(ReportDtos.AnomalyFlag::zScore).reversed()
                .thenComparing(ReportDtos.AnomalyFlag::department)
                .thenComparing(ReportDtos.AnomalyFlag::employeeName));

        return new ReportDtos.AnomalyReportResponse(y, month, round2(zThreshold), deptSummaries, flags);
    }

    static double mean(double[] values) {
        if (values.length == 0) {
            return 0.0;
        }
        double sum = 0.0;
        for (double v : values) {
            sum += v;
        }
        return sum / values.length;
    }

    static double stdDev(double[] values, double mean) {
        if (values.length < 2) {
            return 0.0;
        }
        double varianceSum = 0.0;
        for (double v : values) {
            double diff = v - mean;
            varianceSum += diff * diff;
        }
        return Math.sqrt(varianceSum / values.length);
    }

    private static double round2(double value) {
        return Math.round(value * 100.0) / 100.0;
    }

    private static String severityOf(double zScore) {
        return zScore >= 3.0 ? "HIGH" : "MODERATE";
    }

    private void requireHr() {
        policy.requireHrOrAdmin(currentEmployee.require(), "view reports");
    }

    private static int requireYear(Integer year) {
        if (year == null) {
            throw new BadRequestException("year is required");
        }
        if (year < 2000 || year > 2100) {
            throw new BadRequestException("year must be between 2000 and 2100");
        }
        return year;
    }

    private static String departmentName(Department department) {
        return department == null ? UNASSIGNED : department.getName();
    }
}
