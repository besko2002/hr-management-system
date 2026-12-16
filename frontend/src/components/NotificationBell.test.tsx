import { screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { describe, expect, it } from 'vitest';
import type { NotificationResponse } from '../api/types';
import {
  makeAttendanceRange,
  makeBalance,
  makeLeaveRequest,
  makePage,
  signedIn,
} from '../test/fixtures';
import { installFetchMock } from '../test/fetchMock';
import { renderApp } from '../test/helpers';

function makeNotification(overrides: Partial<NotificationResponse> = {}): NotificationResponse {
  return {
    id: 'notif-1',
    type: 'LEAVE_APPROVED',
    title: 'Leave request approved',
    message: 'Your ANNUAL leave was approved.',
    readAt: null,
    createdAt: '2025-03-10T09:00:00Z',
    ...overrides,
  };
}

describe('notification bell', () => {
  it('shows unread count, opens drawer, marks one read, and marks all read', async () => {
    const user = userEvent.setup();
    const first = makeNotification({ id: 'notif-1', title: 'Leave request approved' });
    const second = makeNotification({ id: 'notif-2', title: 'Payslip ready for 2025-03' });

    const mock = installFetchMock({
      ...signedIn({ role: 'EMPLOYEE' }),
      'GET /api/attendance/me': { body: makeAttendanceRange() },
      'GET /api/leave/balances/me': { body: [makeBalance()] },
      'GET /api/leave/requests/me': { body: makePage([makeLeaveRequest()]) },
      'GET /api/notifications/unread-count': { body: { unreadCount: 2 } },
      'GET /api/notifications': { body: makePage([first, second]) },
      'PATCH /api/notifications/notif-1/read': {
        body: { ...first, readAt: '2025-03-10T10:00:00Z' },
      },
      'PATCH /api/notifications/read-all': { body: { updatedCount: 1 } },
    });

    renderApp('/');

    const bell = await screen.findByRole('button', { name: 'Notifications (2 unread)' });
    await user.click(bell);

    const drawer = await screen.findByRole('region', { name: 'Notifications' });
    expect(within(drawer).getByText('Leave request approved')).toBeInTheDocument();
    expect(within(drawer).getByText('Payslip ready for 2025-03')).toBeInTheDocument();

    const markButtons = within(drawer).getAllByRole('button', { name: 'Mark read' });
    await user.click(markButtons[0]);
    expect(mock.callsTo('PATCH /api/notifications/notif-1/read')).toHaveLength(1);

    await waitFor(() => {
      expect(screen.getByRole('button', { name: 'Notifications (1 unread)' })).toBeInTheDocument();
    });

    await user.click(within(drawer).getByRole('button', { name: 'Mark all read' }));
    expect(mock.callsTo('PATCH /api/notifications/read-all')).toHaveLength(1);

    await waitFor(() => {
      expect(screen.getByRole('button', { name: 'Notifications' })).toBeInTheDocument();
    });
  });
});
