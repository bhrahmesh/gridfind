'use client';

import { useEffect, useRef, useState, useCallback } from 'react';
import type { Client, StompSubscription } from '@stomp/stompjs';
import type { CalendarChangeNotification, CalendarSyncState } from '@/types/realtime';
import { createCalendarStompClient } from '@/lib/realtime/stompClient';
import {
  BoundedEventDeduplicator,
  CalendarScopeContext,
  isNotificationRelevant,
  parseAndValidateNotification,
} from '@/lib/realtime/calendarRealtime';
import { calculateReconnectDelayMs } from '@/lib/realtime/reconnectPolicy';

interface UseCalendarRealtimeOptions {
  enabled: boolean;
  isAuthenticated: boolean;
  accessToken: string | null;
  refreshSession: () => Promise<string | null>;
  scope: CalendarScopeContext | null;
  onRelevantChange: (notification: CalendarChangeNotification) => void;
  onReconnected: () => void;
}

export function useCalendarRealtime({
  enabled,
  isAuthenticated,
  accessToken,
  refreshSession,
  scope,
  onRelevantChange,
  onReconnected,
}: UseCalendarRealtimeOptions) {
  const [syncState, setSyncState] = useState<CalendarSyncState>('connecting');
  const [lastNotification, setLastNotification] = useState<CalendarChangeNotification | null>(null);

  const clientRef = useRef<Client | null>(null);
  const subscriptionRef = useRef<StompSubscription | null>(null);
  const activeTopicRef = useRef<string | null>(null);
  const reconnectTimerRef = useRef<number | null>(null);
  const attemptRef = useRef<number>(0);
  const wasConnectedBeforeRef = useRef<boolean>(false);
  const stopReconnectingRef = useRef<boolean>(false);
  const manualRestartRef = useRef<boolean>(false);
  const refreshAttemptedOnCloseRef = useRef<boolean>(false);
  const dedupRef = useRef<BoundedEventDeduplicator>(new BoundedEventDeduplicator());

  // Always read latest callbacks & scope without tearing down WebSocket on filter changes
  const scopeRef = useRef<CalendarScopeContext | null>(scope);
  scopeRef.current = scope;
  const onRelevantChangeRef = useRef(onRelevantChange);
  onRelevantChangeRef.current = onRelevantChange;
  const onReconnectedRef = useRef(onReconnected);
  onReconnectedRef.current = onReconnected;
  const refreshSessionRef = useRef(refreshSession);
  refreshSessionRef.current = refreshSession;
  const tokenRef = useRef<string | null>(accessToken);
  tokenRef.current = accessToken;

  const clearReconnectTimer = useCallback(() => {
    if (reconnectTimerRef.current !== null) {
      window.clearTimeout(reconnectTimerRef.current);
      reconnectTimerRef.current = null;
    }
  }, []);

  const unsubscribeCurrent = useCallback(() => {
    if (subscriptionRef.current) {
      try {
        subscriptionRef.current.unsubscribe();
      } catch {
        // Ignore if already disconnected
      }
      subscriptionRef.current = null;
    }
    activeTopicRef.current = null;
  }, []);

  const subscribeToCurrentScope = useCallback((client: Client) => {
    const currentScope = scopeRef.current;
    if (!currentScope || !client.connected) {
      unsubscribeCurrent();
      return;
    }

    const desiredTopic = `/topic/tenants/${currentScope.tenantId}/venues/${currentScope.venueId}/calendar`;
    if (activeTopicRef.current === desiredTopic && subscriptionRef.current) {
      return;
    }

    unsubscribeCurrent();
    activeTopicRef.current = desiredTopic;
    subscriptionRef.current = client.subscribe(desiredTopic, (message) => {
      const notification = parseAndValidateNotification(message.body);
      if (!notification) return;
      if (dedupRef.current.hasSeen(notification.eventId)) return;

      const latestScope = scopeRef.current;
      if (!latestScope) return;

      if (isNotificationRelevant(notification, latestScope)) {
        setLastNotification(notification);
        onRelevantChangeRef.current(notification);
      }
    });
    setSyncState('live');
  }, [unsubscribeCurrent]);

  // Keep topic subscription aligned with selected tenant/venue without reconnecting WS
  useEffect(() => {
    const client = clientRef.current;
    if (client && client.connected && scope) {
      subscribeToCurrentScope(client);
    } else if (!scope) {
      unsubscribeCurrent();
    }
  }, [scope?.tenantId, scope?.venueId, subscribeToCurrentScope, unsubscribeCurrent, scope]);

  // Controlled STOMP connection lifecycle
  useEffect(() => {
    if (!enabled || !isAuthenticated || !accessToken) {
      clearReconnectTimer();
      unsubscribeCurrent();
      if (clientRef.current) {
        const c = clientRef.current;
        clientRef.current = null;
        c.deactivate();
      }
      attemptRef.current = 0;
      wasConnectedBeforeRef.current = false;
      setSyncState(isAuthenticated ? 'polling_fallback' : 'offline');
      return;
    }

    let disposed = false;
    stopReconnectingRef.current = false;
    refreshAttemptedOnCloseRef.current = false;

    const reactivateClient = async (c: Client) => {
      manualRestartRef.current = true;
      try {
        await c.deactivate({ force: true });
      } catch {
        // Ignore errors when forcing shutdown on an already closed socket.
      } finally {
        manualRestartRef.current = false;
      }
      if (!disposed && !stopReconnectingRef.current && clientRef.current === c) {
        c.activate();
      }
    };

    const scheduleReconnect = () => {
      if (disposed || stopReconnectingRef.current) return;
      if (typeof navigator !== 'undefined' && navigator.onLine === false) {
        setSyncState('offline');
        return;
      }

      const delay = calculateReconnectDelayMs(attemptRef.current);
      attemptRef.current += 1;
      setSyncState(attemptRef.current > 2 ? 'polling_fallback' : 'reconnecting');

      clearReconnectTimer();
      reconnectTimerRef.current = window.setTimeout(() => {
        if (!disposed && !stopReconnectingRef.current && clientRef.current) {
          void reactivateClient(clientRef.current);
        }
      }, delay);
    };

    const resolveToken = async (): Promise<string | null> => {
      if (tokenRef.current) return tokenRef.current;
      return refreshSessionRef.current();
    };

    const client = createCalendarStompClient({
      resolveToken,
      onConnect: () => {
        if (disposed) return;
        clearReconnectTimer();
        const isReconnect = wasConnectedBeforeRef.current;
        wasConnectedBeforeRef.current = true;
        attemptRef.current = 0;
        refreshAttemptedOnCloseRef.current = false;

        subscribeToCurrentScope(client);
        if (isReconnect) {
          onReconnectedRef.current();
        }
      },
      onStompError: async (frame) => {
        if (disposed) return;
        const msg = (frame.headers?.['message'] || '').toLowerCase();
        unsubscribeCurrent();

        // Permanent authorization denial (e.g. revoked membership or customer role)
        if (
          msg.includes('revoked') ||
          msg.includes('not permit') ||
          msg.includes('active membership') ||
          msg.includes('suspended')
        ) {
          stopReconnectingRef.current = true;
          setSyncState('polling_fallback');
          await client.deactivate();
          return;
        }

        // Expired or invalid access token -> try one deduplicated refresh
        if ((msg.includes('expired') || msg.includes('jwt') || msg.includes('unauthenticated')) &&
            !refreshAttemptedOnCloseRef.current) {
          refreshAttemptedOnCloseRef.current = true;
          const fresh = await refreshSessionRef.current();
          if (disposed) return;
          if (!fresh) {
            stopReconnectingRef.current = true;
            setSyncState('session_expired');
            await client.deactivate();
            return;
          }
          scheduleReconnect();
          return;
        }

        scheduleReconnect();
      },
      onWebSocketClose: async (evt) => {
        if (disposed) return;
        unsubscribeCurrent();
        if (manualRestartRef.current) {
          return;
        }

        if (evt.code === 4403) {
          stopReconnectingRef.current = true;
          setSyncState('polling_fallback');
          onReconnectedRef.current();
          return;
        }

        if (evt.code === 4401 && !refreshAttemptedOnCloseRef.current) {
          refreshAttemptedOnCloseRef.current = true;
          const fresh = await refreshSessionRef.current();
          if (disposed) return;
          if (!fresh) {
            stopReconnectingRef.current = true;
            setSyncState('session_expired');
            return;
          }
        }

        scheduleReconnect();
      },
      onWebSocketError: () => {
        if (disposed) return;
        if (typeof navigator !== 'undefined' && navigator.onLine === false) {
          setSyncState('offline');
        }
      },
    });

    clientRef.current = client;
    setSyncState('connecting');
    client.activate();

    const handleOnline = () => {
      if (disposed || stopReconnectingRef.current || !clientRef.current) return;
      // Always restart socket & reconcile via REST even if the TCP handle had not timed out yet
      clearReconnectTimer();
      attemptRef.current = 0;
      setSyncState('reconnecting');
      void reactivateClient(clientRef.current);
    };

    const handleOffline = () => {
      if (!disposed) {
        clearReconnectTimer();
        setSyncState('offline');
      }
    };

    window.addEventListener('online', handleOnline);
    window.addEventListener('offline', handleOffline);

    const dedup = dedupRef.current;
    return () => {
      disposed = true;
      window.removeEventListener('online', handleOnline);
      window.removeEventListener('offline', handleOffline);
      clearReconnectTimer();
      unsubscribeCurrent();
      dedup.clear();
      clientRef.current = null;
      client.deactivate();
    };
  }, [
    enabled,
    isAuthenticated,
    accessToken,
    clearReconnectTimer,
    unsubscribeCurrent,
    subscribeToCurrentScope,
  ]);

  const retryConnection = useCallback(() => {
    const client = clientRef.current;
    if (!client) return;
    stopReconnectingRef.current = false;
    attemptRef.current = 0;
    refreshAttemptedOnCloseRef.current = false;
    clearReconnectTimer();
    setSyncState('connecting');
    void (async () => {
      manualRestartRef.current = true;
      try {
        await client.deactivate({ force: true });
      } catch {
        // Ignore deactivate errors on closed sockets.
      } finally {
        manualRestartRef.current = false;
      }
      if (!stopReconnectingRef.current && clientRef.current === client) {
        client.activate();
      }
    })();
  }, [clearReconnectTimer]);

  return {
    syncState,
    lastNotification,
    retryConnection,
  };
}
