'use client';

import { useState, useEffect, useCallback } from 'react';
import { fetchBackendHealth, type HealthResponse } from '@/lib/api/client';

export type BackendStatus = 'connecting' | 'connected' | 'unavailable';

export interface UseBackendHealthResult {
  status: BackendStatus;
  data: HealthResponse | null;
  error: string | null;
  lastChecked: Date | null;
  retry: () => void;
}

/**
 * React hook that polls the backend health endpoint.
 *
 * Usage:
 *   const { status, retry } = useBackendHealth();
 */
export function useBackendHealth(
  pollIntervalMs = 30_000
): UseBackendHealthResult {
  const [status, setStatus] = useState<BackendStatus>('connecting');
  const [data, setData] = useState<HealthResponse | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [lastChecked, setLastChecked] = useState<Date | null>(null);

  const check = useCallback(async () => {
    setStatus('connecting');
    const result = await fetchBackendHealth();
    setLastChecked(new Date());

    if (result.ok && result.data.status === 'UP') {
      setStatus('connected');
      setData(result.data);
      setError(null);
    } else {
      setStatus('unavailable');
      setData(null);
      setError(result.ok ? 'Unexpected response from server' : result.error);
    }
  }, []);

  // Initial check on mount
  useEffect(() => {
    check();
  }, [check]);

  // Polling
  useEffect(() => {
    const interval = setInterval(check, pollIntervalMs);
    return () => clearInterval(interval);
  }, [check, pollIntervalMs]);

  return { status, data, error, lastChecked, retry: check };
}
