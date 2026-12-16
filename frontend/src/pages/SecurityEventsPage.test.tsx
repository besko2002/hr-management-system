import { screen, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { describe, expect, it } from 'vitest';
import type { SecurityEventResponse } from '../api/types';
import { makeAudit, makeEmployee, makePage, signedIn } from '../test/fixtures';
import { installFetchMock } from '../test/fetchMock';
import { renderApp } from '../test/helpers';

function makeSecurityEvent(
  overrides: Partial<SecurityEventResponse> = {},
): SecurityEventResponse {
  return {
    id: 1,
    type: 'LOGOUT',
    email: 'nadia@hr.local',
    clientIp: '198.51.100.42',
    employeeId: 'emp-1',
    detail: 'Signed out',
    occurredAt: '2025-03-10T12:00:00Z',
    ...overrides,
  };
}

describe('security events console', () => {
  it('renders security events and filters by type and actor for HR/ADMIN', async () => {
    const user = userEvent.setup();
    const mock = installFetchMock({
      ...signedIn({ role: 'HR' }),
      'GET /api/audit/security-events': {
        body: makePage([
          makeSecurityEvent({ id: 1, type: 'LOGIN_FAILED', clientIp: '10.0.0.5', detail: 'Wrong credentials' }),
          makeSecurityEvent({ id: 2, type: 'LOGOUT', clientIp: '198.51.100.42', detail: 'Signed out' }),
        ]),
      },
    });

    renderApp('/security-events');

    const table = await screen.findByRole('table', { name: 'Security events' });
    expect(within(table).getByText('198.51.100.42')).toBeInTheDocument();
    expect(within(table).getByText('Wrong credentials')).toBeInTheDocument();

    await user.selectOptions(screen.getByLabelText('Event type'), 'LOGOUT');
    await user.type(screen.getByLabelText('Actor or email'), 'nadia');

    expect(
      mock.urlsFor('GET', '/api/audit/security-events').some((url) =>
        url.includes('type=LOGOUT') && url.includes('actor=nadia'),
      ),
    ).toBe(true);
  });

  it('denies access to non-HR employees on /security-events', async () => {
    installFetchMock(signedIn({ role: 'EMPLOYEE' }));

    renderApp('/security-events');

    expect(await screen.findByRole('heading', { name: /do not have access/i })).toBeInTheDocument();
  });

  it('shows account security events inside the employee Audit tab sub-view', async () => {
    const user = userEvent.setup();
    const mock = installFetchMock({
      ...signedIn({ role: 'HR' }),
      'GET /api/employees/emp-1': { body: makeEmployee({ email: 'nadia@hr.local' }) },
      'GET /api/departments': { body: [] },
      'GET /api/audit/employees/emp-1': { body: makePage([makeAudit()]) },
      'GET /api/audit/security-events': {
        body: makePage([makeSecurityEvent({ type: 'PASSWORD_CHANGED', clientIp: '192.0.2.11' })]),
      },
    });

    renderApp('/employees/emp-1');
    await user.click(await screen.findByRole('tab', { name: 'Audit' }));
    await user.click(await screen.findByRole('button', { name: 'Security events' }));

    const table = await screen.findByRole('table', { name: 'Account security events' });
    expect(within(table).getByText('192.0.2.11')).toBeInTheDocument();
    expect(
      mock.urlsFor('GET', '/api/audit/security-events').some((url) =>
        url.includes('actor=nadia%40hr.local'),
      ),
    ).toBe(true);
  });
});
