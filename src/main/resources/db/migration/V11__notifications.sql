-- In-app notifications pushed in real time via SSE and persisted per recipient.

create table notifications (
    id           uuid         not null primary key,
    recipient_id uuid         not null,
    type         varchar(40)  not null,
    title        varchar(160) not null,
    message      varchar(500) not null,
    read_at      timestamptz,
    created_at   timestamptz  not null default now(),

    constraint notifications_recipient_fk foreign key (recipient_id)
        references employees (id) on delete cascade,
    constraint notifications_type_check check (
        type in ('LEAVE_SUBMITTED', 'LEAVE_APPROVED', 'LEAVE_REJECTED',
                 'PAYROLL_FINALIZED', 'PASSWORD_RESET')
    )
);

create index notifications_recipient_created_idx
    on notifications (recipient_id, created_at desc);

create index notifications_recipient_unread_idx
    on notifications (recipient_id)
    where read_at is null;
