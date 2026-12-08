'use client';

import React, { useEffect, useState } from 'react';

interface HoldCountdownProps {
  expiresAt: string;   // ISO-8601 UTC
  serverTime: string;  // ISO-8601 UTC (from API response)
  onExpired?: () => void;
}

export function HoldCountdown({ expiresAt, serverTime, onExpired }: HoldCountdownProps) {
  const [remaining, setRemaining] = useState<number>(0);

  useEffect(() => {
    // Calculate initial skew between server and client clocks
    const serverMs = new Date(serverTime).getTime();
    const clientMs = Date.now();
    const skewMs = serverMs - clientMs;

    const expiresMs = new Date(expiresAt).getTime();

    function calc() {
      const nowAdjusted = Date.now() + skewMs;
      const diff = expiresMs - nowAdjusted;
      return Math.max(0, Math.floor(diff / 1000));
    }

    setRemaining(calc());

    const timer = setInterval(() => {
      const secs = calc();
      setRemaining(secs);
      if (secs === 0) {
        clearInterval(timer);
        onExpired?.();
      }
    }, 1000);

    return () => clearInterval(timer);
  }, [expiresAt, serverTime, onExpired]);

  const mins = Math.floor(remaining / 60);
  const secs = remaining % 60;
  const isLow = remaining < 60;

  if (remaining === 0) {
    return (
      <span className="text-sm font-semibold text-red-600">Hold Expired</span>
    );
  }

  return (
    <span className={`text-sm font-mono font-bold ${isLow ? 'text-red-600 animate-pulse' : 'text-yellow-700'}`}>
      {mins}:{String(secs).padStart(2, '0')} remaining
    </span>
  );
}
