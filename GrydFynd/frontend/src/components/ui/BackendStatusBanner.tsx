'use client';

import { useBackendHealth } from '@/hooks/useBackendHealth';

const statusConfig = {
  connecting: {
    bg: 'bg-amber-50 border-amber-200',
    dot: 'bg-amber-400 animate-pulse',
    text: 'text-amber-800',
    label: 'Connecting to backend…',
  },
  connected: {
    bg: 'bg-green-50 border-green-200',
    dot: 'bg-green-500',
    text: 'text-green-800',
    label: 'Backend Connected',
  },
  unavailable: {
    bg: 'bg-red-50 border-red-200',
    dot: 'bg-red-500',
    text: 'text-red-800',
    label: 'Backend Unavailable',
  },
} as const;

/**
 * Live backend connection status banner.
 * Calls GET /api/v1/health and displays the real response.
 * Never hardcodes a "connected" state.
 */
export default function BackendStatusBanner() {
  const { status, error, lastChecked, retry } = useBackendHealth();
  const cfg = statusConfig[status];

  return (
    <div className={`border-b px-4 py-2 ${cfg.bg}`}>
      <div className="max-w-7xl mx-auto flex items-center justify-between gap-4">
        <div className="flex items-center gap-2">
          <span className={`w-2 h-2 rounded-full flex-shrink-0 ${cfg.dot}`} />
          <span className={`text-xs font-medium ${cfg.text}`}>{cfg.label}</span>
          {status === 'unavailable' && error && (
            <span className="text-xs text-red-600 hidden sm:inline">— {error}</span>
          )}
        </div>

        <div className="flex items-center gap-4">
          {lastChecked && (
            <span className="text-xs text-gray-400 hidden sm:inline">
              Checked {lastChecked.toLocaleTimeString()}
            </span>
          )}
          {status === 'unavailable' && (
            <button
              onClick={retry}
              className="text-xs font-medium text-red-700 hover:text-red-900 underline"
            >
              Retry
            </button>
          )}
        </div>
      </div>
    </div>
  );
}
