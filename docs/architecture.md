# HR architecture and domain rules

The application is a Spring Boot modular monolith backed by PostgreSQL, with a
React + TypeScript frontend. The [module map](../README.md#module-map) describes
the code structure; the notes below explain the main domain boundaries.

## Organization and access

Employees form a manager hierarchy. Recursive SQL CTEs find descendants,
ancestors, and reporting chains, and manager changes reject cycles inside the
same transaction.

Roles are `ADMIN`, `HR`, and `EMPLOYEE`. Manager access comes from the reporting
hierarchy rather than a separate role. Salary is visible only to the employee,
HR, and ADMIN; manager-facing DTOs omit it. Users cannot change their own salary,
and only ADMIN can change ADMIN privileges. Terminated accounts lose access,
including access through previously issued tokens.

## Leave and attendance

Leave requests follow an approval workflow, enforce balances and overlap rules,
and use configured working days and holidays. Approval is scoped to the
requester's manager, with HR handling employees without a manager. Attendance
records check-in/out, lateness, and overtime, with one open session at a time.

The [leave rules](../README.md#leave-rules) and
[attendance rules](../README.md#attendance-rules) define eligibility, permissions,
and concurrency behavior.

## Payroll, audit, and exports

Payroll calculations use `BigDecimal` with explicit rounding. A pure calculator
produces an inspectable breakdown of base pay, adjustments, deductions, and net
pay. Tax and insurance rules are illustrative and configurable.

A `(run_year, run_month)` unique constraint enforces one payroll run per month,
including concurrent requests. A draft run can be recalculated; finalized runs
cannot be changed. Payslips capture immutable calculation snapshots rather than
reading current employee values when rendered later.

Hibernate Envers records audited changes. Payslips can be exported as PDFs, and
payroll and attendance data can be exported to Excel. See the
[payroll documentation](../README.md#payroll-rules) for formulas, snapshots, and
run transitions, and [deployment guide](DEPLOYMENT.md) for runtime configuration.
