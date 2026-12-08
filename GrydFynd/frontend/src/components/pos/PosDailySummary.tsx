'use client';

import React from 'react';
import type { PosDailySummaryResponse } from '@/types/pos';
import { formatPaise } from '@/lib/calendar/timezone';

interface PosDailySummaryProps {
  summary: PosDailySummaryResponse | null;
  isLoading: boolean;
}

export function PosDailySummary({ summary, isLoading }: PosDailySummaryProps) {
  if (isLoading && !summary) {
    return (
      <div className="bg-white rounded-xl border border-gray-200 p-4 text-xs text-gray-400">
        Loading daily operational summary...
      </div>
    );
  }
  if (!summary) return null;

  return (
    <div className="bg-white rounded-xl border border-gray-200 p-4 shadow-xs space-y-3">
      <div className="flex flex-wrap items-center justify-between gap-2">
        <div>
          <h3 className="text-sm font-bold text-gray-900">
            Daily POS Summary — {summary.venueName} ({summary.date})
          </h3>
          <p className="text-[11px] text-gray-500">
            Created bookings vs. reservations scheduled on {summary.date} ({summary.venueTimezone})
          </p>
        </div>
      </div>

      <div className="grid grid-cols-2 sm:grid-cols-4 lg:grid-cols-6 gap-3 text-xs">
        <div className="p-2.5 rounded-lg bg-gray-50 border border-gray-100">
          <span className="text-gray-500">Created Assisted</span>
          <p className="text-base font-bold text-gray-900 mt-0.5">{summary.createdAssistedBookingsCount}</p>
          <span className="text-[10px] text-gray-500">
            W:{summary.createdWalkInCount} P:{summary.createdPhoneCount} WA:{summary.createdWhatsAppCount} E:{summary.createdExternalCount}
          </span>
        </div>
        <div className="p-2.5 rounded-lg bg-gray-50 border border-gray-100">
          <span className="text-gray-500">Created Online</span>
          <p className="text-base font-bold text-gray-900 mt-0.5">{summary.createdOnlineBookingsCount}</p>
        </div>
        <div className="p-2.5 rounded-lg bg-emerald-50 border border-emerald-100">
          <span className="text-emerald-700">Scheduled Confirmed</span>
          <p className="text-base font-bold text-emerald-900 mt-0.5">{summary.scheduledConfirmedCount}</p>
        </div>
        <div className="p-2.5 rounded-lg bg-gray-50 border border-gray-100">
          <span className="text-gray-500">Scheduled Cancelled</span>
          <p className="text-base font-bold text-gray-700 mt-0.5">{summary.scheduledCancelledCount}</p>
        </div>

        {summary.financialsVisible && (
          <>
            <div className="p-2.5 rounded-lg bg-brand-50 border border-brand-100">
              <span className="text-brand-700">Received Today</span>
              <p className="text-base font-bold text-brand-900 mt-0.5">
                {formatPaise(summary.paymentsReceivedTodayTotalPaise ?? 0)}
              </p>
              <span className="text-[10px] text-brand-700">
                Cash {formatPaise(summary.paymentsReceivedTodayCashPaise ?? 0)} • UPI {formatPaise(summary.paymentsReceivedTodayUpiOfflinePaise ?? 0)}
              </span>
            </div>
            <div className="p-2.5 rounded-lg bg-amber-50 border border-amber-100">
              <span className="text-amber-800">Scheduled Outstanding</span>
              <p className="text-base font-bold text-amber-900 mt-0.5">
                {formatPaise(summary.scheduledOutstandingBalancePaise ?? 0)}
              </p>
              <span className="text-[10px] text-amber-800">
                Value {formatPaise(summary.scheduledConfirmedBookingValuePaise ?? 0)}
              </span>
            </div>
          </>
        )}
      </div>

      {summary.financialsVisible && summary.paymentBasisDisclaimer && (
        <p className="text-[11px] text-gray-500">{summary.paymentBasisDisclaimer}</p>
      )}
    </div>
  );
}
