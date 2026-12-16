-- Variable monthly payroll adjustments (bonuses, allowances, deductions)
-- and denormalized adjustment totals on payslips for streaming register exports.

create table payroll_adjustments (
    id          uuid           not null primary key,
    employee_id uuid           not null,
    run_year    integer        not null,
    run_month   integer        not null,
    type        varchar(20)    not null,
    amount      numeric(12, 2) not null,
    reason      varchar(400)   not null,
    created_by  uuid,
    created_at  timestamptz    not null default now(),

    constraint payroll_adjustments_employee_fk foreign key (employee_id)
        references employees (id) on delete cascade,
    constraint payroll_adjustments_creator_fk foreign key (created_by)
        references employees (id) on delete set null,
    constraint payroll_adjustments_type_check check (type in ('BONUS', 'ALLOWANCE', 'DEDUCTION')),
    constraint payroll_adjustments_amount_check check (amount > 0),
    constraint payroll_adjustments_year_check check (run_year between 2000 and 2100),
    constraint payroll_adjustments_month_check check (run_month between 1 and 12)
);

create index payroll_adjustments_period_emp_idx
    on payroll_adjustments (run_year, run_month, employee_id);

alter table payslips
    add column adjustment_additions numeric(12, 2) not null default 0.00,
    add column adjustment_deductions numeric(12, 2) not null default 0.00;
