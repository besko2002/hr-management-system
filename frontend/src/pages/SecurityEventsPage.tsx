import { useState } from 'react';
import { api } from '../api/api';
import type { PageResponse, SecurityEventResponse, SecurityEventType } from '../api/types';
import { Banner } from '../components/Banner';
import { Pagination } from '../components/Pagination';
import { Card, EmptyState, Loading, PageHeader } from '../components/states';
import { StatusChip } from '../components/StatusChip';
import { formatDateTime } from '../lib/format';
import { useResource } from '../lib/useResource';

const PAGE_SIZE = 20;

const EVENT_TYPES: readonly { value: '' | SecurityEventType; label: string }[] = [
  { value: '', label: 'All event types' },
  { value: 'LOGIN_SUCCEEDED', label: 'Login succeeded' },
  { value: 'LOGIN_FAILED', label: 'Login failed' },
  { value: 'ACCOUNT_LOCKED', label: 'Account locked' },
  { value: 'PASSWORD_CHANGED', label: 'Password changed' },
  { value: 'LOGOUT', label: 'Logout' },
];

export function SecurityEventsPage(): JSX.Element {
  const [type, setType] = useState<'' | SecurityEventType>('');
  const [actor, setActor] = useState('');
  const [page, setPage] = useState(0);

  const trimmedActor = actor.trim();
  const events = useResource<PageResponse<SecurityEventResponse>>(
    (signal) =>
      api.securityEvents(
        {
          type: type === '' ? undefined : type,
          actor: trimmedActor.length > 0 ? trimmedActor : undefined,
          page,
          size: PAGE_SIZE,
        },
        signal,
      ),
    `security-events-${type}-${trimmedActor}-${String(page)}`,
  );

  return (
    <>
      <PageHeader
        title="Security events"
        subtitle="Authentication activity, lockouts, password rotations and server-side sign-outs."
      />

      <Card title="Filters">
        <div className="filter-row">
          <label className="inline-field" htmlFor="sec-event-type">
            <span>Event type</span>
            <select
              id="sec-event-type"
              value={type}
              onChange={(event) => {
                setType(event.target.value as '' | SecurityEventType);
                setPage(0);
              }}
            >
              {EVENT_TYPES.map((option) => (
                <option key={option.value || 'ALL'} value={option.value}>
                  {option.label}
                </option>
              ))}
            </select>
          </label>
          <label className="inline-field" htmlFor="sec-event-actor">
            <span>Actor or email</span>
            <input
              id="sec-event-actor"
              type="search"
              placeholder="Search email or employee UUID…"
              value={actor}
              onChange={(event) => {
                setActor(event.target.value);
                setPage(0);
              }}
            />
          </label>
        </div>
      </Card>

      <Card title="Event log">
        {events.loading && <Loading label="Loading security events…" />}
        {events.error !== null && <Banner>{events.error}</Banner>}
        {events.data !== null && events.data.content.length === 0 && (
          <EmptyState
            title="No security events match your filters."
            hint="Sign-ins, failed attempts, lockouts, password changes and sign-outs appear here."
          />
        )}
        {events.data !== null && events.data.content.length > 0 && (
          <>
            <table className="table">
              <caption className="sr-only">Security events</caption>
              <thead>
                <tr>
                  <th scope="col">Event</th>
                  <th scope="col">Account</th>
                  <th scope="col">Client IP</th>
                  <th scope="col">Detail</th>
                  <th scope="col">Occurred at</th>
                </tr>
              </thead>
              <tbody>
                {events.data.content.map((ev) => (
                  <tr key={ev.id}>
                    <th scope="row">
                      <StatusChip status={ev.type} />
                    </th>
                    <td>{ev.email ?? '—'}</td>
                    <td>
                      <code>{ev.clientIp ?? '—'}</code>
                    </td>
                    <td>{ev.detail ?? '—'}</td>
                    <td>{formatDateTime(ev.occurredAt)}</td>
                  </tr>
                ))}
              </tbody>
            </table>
            <Pagination
              page={events.data.page}
              totalPages={events.data.totalPages}
              totalElements={events.data.totalElements}
              onChange={setPage}
              busy={events.loading}
            />
          </>
        )}
      </Card>
    </>
  );
}
