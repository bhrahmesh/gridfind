'use client';

import React from 'react';
import type { CalendarSyncState } from '@/types/realtime';

interface CalendarConnectionStatusProps {
  syncState: CalendarSyncState;
  isStale: boolean;
  lastRefreshedAt: Date | null;
  onRetryConnection?: () => void;
}

const STATE_UI: Record<
  CalendarSyncState,
  { label: string; dot: string; badge: string }
> = {
  live: {
    label: 'Live Sync',
    dot: 'bg-emerald-500 animate-pulse',
    badge: 'bg-emerald-50 text-emerald-800 border-emerald-200',
  },
  connecting: {
    label: 'Connecting…',
    dot: 'bg-amber-400 animate-pulse',
    badge: 'bg-amber-50 text-amber-800 border-amber-200',
  },
  reconnecting: {
    label: 'Reconnecting…',
    dot: 'bg-amber-500 animate-pulse',
    badge: 'bg-amber-50 text-amber-800 border-amber-200',
  },
  polling_fallback: {
    label: 'Polling Fallback (30s)',
    dot: 'bg-blue-500',
    badge: 'bg-blue-50 text-blue-800 border-blue-200',
  },
  offline: {
    label: 'Offline',
    dot: 'bg-gray-400',
    badge: 'bg-gray-100 text-gray-700 border-gray-300',
  },
  session_expired: {
    label: 'Session Expired',
    dot: 'bg-red-500',
    badge: 'bg-red-50 text-red-800 border-red-200',
  },
};

export function CalendarConnectionStatus({
  syncState,
  isStale,
  lastRefreshedAt,
  onRetryConnection,
}: CalendarConnectionStatusProps) {
  const ui = STATE_UI[syncState] ?? STATE_UI.polling_fallback;

  return (
    <div className="inline-flex flex-wrap items-center gap-2">
      <span
        role="status"
        aria-live="polite"
        className={`inline-flex items-center gap-1.5 rounded-full border px-2.5 py-1 text-[11px] font-semibold ${ui.badge}`}
      >
        <span className={`w-2 h-2 rounded-full ${ui.dot}`} aria-hidden="true" />
        <span>{ui.label}</span>
      </span>

      {isStale && (
        <span className="inline-flex items-center rounded-full border border-amber-300 bg-amber-50 px-2 py-0.5 text-[10px] font-semibold text-amber-900">
          Stale Snapshot
        </span>
      )}

      {lastRefreshedAt && (
        <span className="text-[11px] text-gray-500">
          Synced{' '}
          {lastRefreshedAt.toLocaleTimeString([], {
            hour: '2-digit',
            minute: '2-digit',
            second: '2-digit',
          })}
        </span>
      )}

      {(syncState === 'polling_fallback' || syncState === 'offline') && onRetryConnection && (
        <button
          type="button"
          onClick={onRetryConnection}
          className="text-[11px] font-semibold text-brand-700 hover:underline"
        >
          Reconnect
        </button>
      )}
    </div>
  );
}
