/**
 * Exponential backoff with jitter for WebSocket STOMP reconnection.
 * Progression: 1s -> 2s -> 4s -> 8s -> 16s -> capped at 30s (+ up to 25% jitter).
 */
export const RECONNECT_BASE_MS = 1000;
export const RECONNECT_MAX_MS = 30000;

export function calculateReconnectDelayMs(attempt: number): number {
  const clampedAttempt = Math.max(0, Math.min(attempt, 10));
  const exponential = Math.min(RECONNECT_MAX_MS, RECONNECT_BASE_MS * Math.pow(2, clampedAttempt));
  const jitter = Math.floor(Math.random() * Math.min(1000, exponential * 0.25));
  return exponential + jitter;
}
