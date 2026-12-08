'use client';

import { useState, useEffect, useCallback, useRef } from 'react';
import { fetchOwnerCalendar, fetchCalendarSummary } from '@/lib/api/calendar';
import type {
  CalendarQueryParams,
  CalendarResponse,
  CalendarSummary,
} from '@/types/calendar';
import type { CalendarSyncState } from '@/types/realtime';

export const CALENDAR_FALLBACK_POLL_MS = 30000;
export const CALENDAR_LIVE_RECONCILE_MS = 60000;
export const REALTIME_DEBOUNCE_MS = 350;
export const REALTIME_MAX_WAIT_MS = 1500;

interface UseOwnerCalendarOptions {
  tenantId: string;
  venueId: string;
  queryParams: CalendarQueryParams | null;
  isAuthenticated: boolean;
  syncState?: CalendarSyncState;
  pollingEnabled?: boolean;
}

export function useOwnerCalendar({
  tenantId,
  venueId,
  queryParams,
  isAuthenticated,
  syncState = 'polling_fallback',
  pollingEnabled = true,
}: UseOwnerCalendarOptions) {
  const [calendar, setCalendar] = useState<CalendarResponse | null>(null);
  const [summary, setSummary] = useState<CalendarSummary | null>(null);
  const [isLoading, setIsLoading] = useState<boolean>(false);
  const [isRefreshing, setIsRefreshing] = useState<boolean>(false);
  const [error, setError] = useState<string | null>(null);
  const [isStale, setIsStale] = useState<boolean>(false);
  const [lastRefreshedAt, setLastRefreshedAt] = useState<Date | null>(null);

  const requestSeqRef = useRef<number>(0);
  const inFlightRef = useRef<boolean>(false);
  const pendingDirtyRef = useRef<boolean>(false);
  const abortControllerRef = useRef<AbortController | null>(null);
  const activeScopeKeyRef = useRef<string>('');
  const debounceTimerRef = useRef<number | null>(null);
  const firstPendingAtRef = useRef<number | null>(null);

  const scopeKey = `${tenantId}:${venueId}`;
  const serializedParams = queryParams ? JSON.stringify(queryParams) : '';

  useEffect(() => {
    if (activeScopeKeyRef.current !== scopeKey) {
      activeScopeKeyRef.current = scopeKey;
      pendingDirtyRef.current = false;
      if (debounceTimerRef.current !== null) {
        window.clearTimeout(debounceTimerRef.current);
        debounceTimerRef.current = null;
      }
      firstPendingAtRef.current = null;
      setCalendar(null);
      setSummary(null);
      setError(null);
      setIsStale(false);
    }
  }, [scopeKey]);

  const loadCalendar = useCallback(
    async (isBackgroundPoll = false) => {
      if (!isAuthenticated || !tenantId || !venueId || !queryParams) {
        return;
      }

      if (isBackgroundPoll && inFlightRef.current) {
        pendingDirtyRef.current = true;
        return;
      }

      if (!isBackgroundPoll && abortControllerRef.current) {
        abortControllerRef.current.abort();
      }

      const controller = new AbortController();
      abortControllerRef.current = controller;

      const reqId = ++requestSeqRef.current;
      const capturedScope = `${tenantId}:${venueId}`;
      inFlightRef.current = true;
      pendingDirtyRef.current = false;

      if (!isBackgroundPoll) {
        setIsLoading((prev) => (prev || calendar === null ? calendar === null : false));
        setIsRefreshing(true);
      }

      try {
        const [calRes, sumRes] = await Promise.all([
          fetchOwnerCalendar(tenantId, queryParams, controller.signal),
          fetchCalendarSummary(tenantId, queryParams, controller.signal),
        ]);

        if (
          reqId !== requestSeqRef.current ||
          capturedScope !== activeScopeKeyRef.current ||
          controller.signal.aborted
        ) {
          return;
        }

        if (calRes.ok && calRes.data) {
          setCalendar(calRes.data);
          if (sumRes.ok && sumRes.data) {
            setSummary(sumRes.data);
          }
          setError(null);
          setIsStale(false);
          setLastRefreshedAt(new Date());
        } else if (!calRes.ok) {
          if (calRes.status === 401 || calRes.status === 403) {
            setError(calRes.error);
          } else {
            setError(calRes.error || 'Failed to load calendar');
            if (calendar !== null) {
              setIsStale(true);
            }
          }
        }
      } finally {
        if (reqId === requestSeqRef.current) {
          inFlightRef.current = false;
          setIsLoading(false);
          setIsRefreshing(false);
          // Follow-up coalesced refresh if notifications arrived mid-flight
          if (pendingDirtyRef.current && capturedScope === activeScopeKeyRef.current) {
            pendingDirtyRef.current = false;
            window.setTimeout(() => {
              loadCalendar(true);
            }, 50);
          }
        }
      }
    },
    // eslint-disable-next-line react-hooks/exhaustive-deps
    [isAuthenticated, tenantId, venueId, serializedParams]
  );

  // Fetch on mount & whenever selection/filters change
  useEffect(() => {
    loadCalendar(false);
    return () => {
      if (abortControllerRef.current) {
        abortControllerRef.current.abort();
      }
    };
  }, [loadCalendar]);

  // Debounced coalesced trigger for WebSocket invalidation bursts
  const scheduleRealtimeRefresh = useCallback(() => {
    if (inFlightRef.current) {
      pendingDirtyRef.current = true;
    }

    const now = Date.now();
    if (firstPendingAtRef.current === null) {
      firstPendingAtRef.current = now;
    }

    const elapsed = now - firstPendingAtRef.current;
    const remainingMax = Math.max(0, REALTIME_MAX_WAIT_MS - elapsed);
    const delay = Math.min(REALTIME_DEBOUNCE_MS, remainingMax);

    if (debounceTimerRef.current !== null) {
      window.clearTimeout(debounceTimerRef.current);
    }

    debounceTimerRef.current = window.setTimeout(() => {
      debounceTimerRef.current = null;
      firstPendingAtRef.current = null;
      loadCalendar(true);
    }, delay);
  }, [loadCalendar]);

  useEffect(() => {
    return () => {
      if (debounceTimerRef.current !== null) {
        window.clearTimeout(debounceTimerRef.current);
      }
    };
  }, []);

  // Connection-aware single polling timer (60s when Live, 30s fallback otherwise)
  useEffect(() => {
    if (
      !pollingEnabled ||
      !isAuthenticated ||
      !tenantId ||
      !venueId ||
      !queryParams ||
      syncState === 'session_expired'
    ) {
      return;
    }

    const intervalMs =
      syncState === 'live' ? CALENDAR_LIVE_RECONCILE_MS : CALENDAR_FALLBACK_POLL_MS;

    const tick = () => {
      if (typeof document !== 'undefined' && document.hidden) {
        return;
      }
      loadCalendar(true);
    };

    const intervalId = window.setInterval(tick, intervalMs);

    const handleVisibilityChange = () => {
      if (!document.hidden) {
        loadCalendar(true);
      }
    };
    document.addEventListener('visibilitychange', handleVisibilityChange);

    return () => {
      window.clearInterval(intervalId);
      document.removeEventListener('visibilitychange', handleVisibilityChange);
    };
  }, [
    pollingEnabled,
    isAuthenticated,
    tenantId,
    venueId,
    queryParams,
    syncState,
    loadCalendar,
  ]);

  const refreshNow = useCallback(() => {
    return loadCalendar(false);
  }, [loadCalendar]);

  return {
    calendar,
    summary,
    isLoading,
    isRefreshing,
    error,
    isStale,
    lastRefreshedAt,
    refreshNow,
    scheduleRealtimeRefresh,
  };
}
