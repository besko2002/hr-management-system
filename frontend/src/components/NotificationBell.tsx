import { useCallback, useEffect, useRef, useState } from 'react';
import { api } from '../api/api';
import { readToken } from '../api/token';
import type { NotificationResponse } from '../api/types';
import { formatDateTime } from '../lib/format';

const POLL_INTERVAL_MS = 30_000;

/**
 * Parses a single SSE frame chunk (lines separated by `\n`) and yields any complete
 * `notification` JSON payloads. Kept pure for clean streaming logic.
 */
function parseSseFrames(
  buffer: string,
  onNotification: (item: NotificationResponse) => void,
): string {
  let rest = buffer;
  let splitIdx = rest.indexOf('\n\n');
  while (splitIdx !== -1) {
    const rawFrame = rest.slice(0, splitIdx);
    rest = rest.slice(splitIdx + 2);
    let eventName = 'message';
    const dataLines: string[] = [];
    for (const rawLine of rawFrame.split(/\r?\n/)) {
      if (rawLine.startsWith('event:')) {
        eventName = rawLine.slice(6).trim();
      } else if (rawLine.startsWith('data:')) {
        dataLines.push(rawLine.slice(5).trim());
      }
    }
    if (eventName === 'notification' && dataLines.length > 0) {
      try {
        const parsed = JSON.parse(dataLines.join('\n')) as NotificationResponse;
        if (typeof parsed.id === 'string' && typeof parsed.title === 'string') {
          onNotification(parsed);
        }
      } catch {
        // Ignore malformed frames without breaking the stream.
      }
    }
    splitIdx = rest.indexOf('\n\n');
  }
  return rest;
}

/**
 * Live Notification Bell & dropdown drawer in the application topbar.
 * Subscribes to `GET /api/notifications/stream` using authenticated `fetch` streaming
 * (keeping the JWT in the Authorization header instead of the URL) and falls back
 * gracefully to unread-count polling when SSE streaming is unavailable.
 */
export function NotificationBell(): JSX.Element {
  const [open, setOpen] = useState(false);
  const [unreadCount, setUnreadCount] = useState(0);
  const [items, setItems] = useState<NotificationResponse[]>([]);
  const [loadingList, setLoadingList] = useState(false);
  const [live, setLive] = useState(false);
  const wrapRef = useRef<HTMLDivElement | null>(null);

  const refreshCount = useCallback((signal?: AbortSignal): void => {
    api
      .unreadNotificationCount(signal)
      .then((res) => {
        if (res && typeof res.unreadCount === 'number') {
          setUnreadCount(res.unreadCount);
        }
      })
      .catch(() => undefined);
  }, []);

  const loadNotifications = useCallback((signal?: AbortSignal): void => {
    setLoadingList(true);
    api
      .notifications(0, 20, signal)
      .then((page) => {
        if (page && Array.isArray(page.content)) {
          setItems(page.content);
        }
      })
      .catch(() => undefined)
      .finally(() => {
        setLoadingList(false);
      });
  }, []);

  // Initial unread badge fetch + SSE subscription with graceful polling fallback.
  useEffect(() => {
    const controller = new AbortController();
    let cancelled = false;
    let pollTimer: number | null = null;

    refreshCount(controller.signal);

    const startPolling = (): void => {
      if (cancelled || pollTimer !== null) {
        return;
      }
      pollTimer = window.setInterval(() => {
        refreshCount(controller.signal);
      }, POLL_INTERVAL_MS);
    };

    const token = readToken();
    if (token !== null && token.length > 0 && typeof TextDecoder !== 'undefined') {
      void (async () => {
        try {
          const response = await fetch('/api/notifications/stream', {
            method: 'GET',
            headers: {
              Accept: 'text/event-stream',
              Authorization: `Bearer ${token}`,
            },
            signal: controller.signal,
          });
          if (
            !response.ok ||
            response.body === null ||
            response.body === undefined ||
            typeof response.body.getReader !== 'function'
          ) {
            startPolling();
            return;
          }
          if (!cancelled) {
            setLive(true);
          }
          const reader = response.body.getReader();
          const decoder = new TextDecoder();
          let buffer = '';
          while (!cancelled) {
            const { value, done } = await reader.read();
            if (done) {
              break;
            }
            buffer += decoder.decode(value, { stream: true }).replace(/\r\n/g, '\n');
            buffer = parseSseFrames(buffer, (incoming) => {
              setUnreadCount((count) => count + 1);
              setItems((prev) =>
                prev.some((existing) => existing.id === incoming.id) ? prev : [incoming, ...prev],
              );
            });
          }
          if (!cancelled) {
            setLive(false);
            startPolling();
          }
        } catch {
          if (!cancelled) {
            setLive(false);
            startPolling();
          }
        }
      })();
    } else {
      startPolling();
    }

    return () => {
      cancelled = true;
      controller.abort();
      if (pollTimer !== null) {
        window.clearInterval(pollTimer);
      }
    };
  }, [refreshCount]);

  // Close drawer on Escape or clicking outside.
  useEffect(() => {
    if (!open) {
      return;
    }
    function onKeyDown(event: KeyboardEvent): void {
      if (event.key === 'Escape') {
        setOpen(false);
      }
    }
    function onMouseDown(event: MouseEvent): void {
      if (wrapRef.current !== null && !wrapRef.current.contains(event.target as Node)) {
        setOpen(false);
      }
    }
    document.addEventListener('keydown', onKeyDown);
    document.addEventListener('mousedown', onMouseDown);
    return () => {
      document.removeEventListener('keydown', onKeyDown);
      document.removeEventListener('mousedown', onMouseDown);
    };
  }, [open]);

  function toggle(): void {
    setOpen((wasOpen) => {
      const next = !wasOpen;
      if (next) {
        loadNotifications();
      }
      return next;
    });
  }

  async function markRead(id: string): Promise<void> {
    try {
      const updated = await api.markNotificationRead(id);
      setItems((prev) => prev.map((item) => (item.id === id ? updated : item)));
      setUnreadCount((count) => Math.max(0, count - 1));
    } catch {
      // Non-fatal UI action; user can retry.
    }
  }

  async function markAllRead(): Promise<void> {
    try {
      await api.markAllNotificationsRead();
      const now = new Date().toISOString();
      setItems((prev) => prev.map((item) => (item.readAt === null ? { ...item, readAt: now } : item)));
      setUnreadCount(0);
    } catch {
      // Non-fatal UI action.
    }
  }

  return (
    <div className="notif-wrap" ref={wrapRef}>
      <button
        type="button"
        className="icon-button notif-bell"
        aria-label={
          unreadCount > 0
            ? `Notifications (${String(unreadCount)} unread)`
            : 'Notifications'
        }
        aria-expanded={open}
        aria-haspopup="true"
        onClick={toggle}
      >
        <span aria-hidden="true">🔔</span>
        {unreadCount > 0 && (
          <span className="notif-badge" aria-hidden="true">
            {unreadCount > 99 ? '99+' : unreadCount}
          </span>
        )}
      </button>

      {open && (
        <div className="notif-drawer" role="region" aria-label="Notifications">
          <div className="notif-drawer-header">
            <div className="notif-drawer-title">
              <strong>Notifications</strong>
              {live && <span className="notif-live-dot" title="Live updates connected">Live</span>}
            </div>
            {unreadCount > 0 && (
              <button
                type="button"
                className="button button-small"
                onClick={() => {
                  void markAllRead();
                }}
              >
                Mark all read
              </button>
            )}
          </div>

          <div className="notif-drawer-body">
            {loadingList && items.length === 0 && (
              <p className="muted notif-empty">Loading notifications…</p>
            )}
            {!loadingList && items.length === 0 && (
              <p className="muted notif-empty">You&apos;re all caught up.</p>
            )}
            {items.length > 0 && (
              <ul className="notif-list">
                {items.map((item) => {
                  const unread = item.readAt === null;
                  return (
                    <li
                      key={item.id}
                      className={unread ? 'notif-item notif-item-unread' : 'notif-item'}
                    >
                      <div className="notif-item-head">
                        <span className="notif-item-title">{item.title}</span>
                        {unread && (
                          <button
                            type="button"
                            className="notif-mark-btn"
                            onClick={() => {
                              void markRead(item.id);
                            }}
                          >
                            Mark read
                          </button>
                        )}
                      </div>
                      <p className="notif-item-msg">{item.message}</p>
                      <p className="muted notif-item-time">{formatDateTime(item.createdAt)}</p>
                    </li>
                  );
                })}
              </ul>
            )}
          </div>
        </div>
      )}
    </div>
  );
}
