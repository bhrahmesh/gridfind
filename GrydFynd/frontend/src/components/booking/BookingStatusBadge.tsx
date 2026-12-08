'use client';

import React from 'react';
import type { BookingResponse, BookingStatus } from '@/types/booking';

interface BookingStatusBadgeProps {
  status: BookingStatus;
}

const STATUS_CONFIG: Record<BookingStatus, { label: string; classes: string }> = {
  HELD:            { label: 'Hold Active',     classes: 'bg-yellow-100 text-yellow-800 border-yellow-300' },
  PAYMENT_PENDING: { label: 'Payment Pending', classes: 'bg-blue-100 text-blue-800 border-blue-300' },
  CONFIRMED:       { label: 'Confirmed',       classes: 'bg-green-100 text-green-800 border-green-300' },
  CANCELLED:       { label: 'Cancelled',       classes: 'bg-red-100 text-red-800 border-red-300' },
  EXPIRED:         { label: 'Expired',         classes: 'bg-gray-100 text-gray-600 border-gray-300' },
};

export function BookingStatusBadge({ status }: BookingStatusBadgeProps) {
  const config = STATUS_CONFIG[status] ?? { label: status, classes: 'bg-gray-100 text-gray-700 border-gray-300' };
  return (
    <span className={`inline-flex items-center rounded-full border px-2.5 py-0.5 text-xs font-semibold ${config.classes}`}>
      {config.label}
    </span>
  );
}
