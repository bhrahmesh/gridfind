import { Client, IFrame } from '@stomp/stompjs';
import { getAccessToken, getApiBaseUrl } from '@/lib/api/client';

export function resolveWebSocketUrl(): string {
  const apiBase = getApiBaseUrl();
  const normalized = apiBase.replace(/\/+$/, '');
  const wsBase = normalized
    .replace(/^https:\/\//i, 'wss://')
    .replace(/^http:\/\//i, 'ws://');
  return `${wsBase}/ws`;
}

export interface CreateCalendarStompClientOptions {
  resolveToken: () => Promise<string | null>;
  onConnect: (frame: IFrame) => void;
  onStompError: (frame: IFrame) => void;
  onWebSocketClose: (event: CloseEvent) => void;
  onWebSocketError: () => void;
}

/**
 * Creates a single native-WebSocket STOMP client configured for GrydFynd.
 * Automatic fixed reconnect is disabled (reconnectDelay = 0) so caller-managed
 * jittered exponential backoff and AuthProvider token refresh govern retries.
 */
export function createCalendarStompClient(
  options: CreateCalendarStompClientOptions
): Client {
  const client = new Client({
    brokerURL: resolveWebSocketUrl(),
    reconnectDelay: 0,
    heartbeatIncoming: 10000,
    heartbeatOutgoing: 10000,
    beforeConnect: async () => {
      const current = getAccessToken() || (await options.resolveToken());
      if (!current) {
        throw new Error('No access token available for STOMP CONNECT');
      }
      client.connectHeaders = {
        Authorization: `Bearer ${current}`,
      };
    },
    onConnect: options.onConnect,
    onStompError: options.onStompError,
    onWebSocketClose: options.onWebSocketClose,
    onWebSocketError: options.onWebSocketError,
  });

  return client;
}
