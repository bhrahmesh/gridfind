'use client';

import React, { useState, useEffect } from 'react';
import { fetchCalendarEventDetail } from '@/lib/api/calendar';
import type { CalendarEventDetail } from '@/types/calendar';
import { formatPaise, formatTimeInZone } from '@/lib/calendar/timezone';
import { SOURCE_LABELS, STATUS_STYLES } from './CalendarEvent';

interface ReservationDetailsDrawerProps {
  tenantId: string;
  reservationId: string | null;
  syncVersion?: number;
  onClose: () => void;
  onCancelBooking: (detail: CalendarEventDetail) => void;
  onEditMaintenance: (detail: CalendarEventDetail) => void;
  onReleaseMaintenance: (detail: CalendarEventDetail) => void;
}

export function ReservationDetailsDrawer({
  tenantId,
  reservationId,
  syncVersion = 0,
  onClose,
  onCancelBooking,
  onEditMaintenance,
  onReleaseMaintenance,
}: ReservationDetailsDrawerProps) {
  const [detail, setDetail] = useState<CalendarEventDetail | null>(null);
  const [isLoading, setIsLoading] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const loadedReservationIdRef = React.useRef<string | null>(null);

  useEffect(() => {
    if (!reservationId || !tenantId) {
      loadedReservationIdRef.current = null;
      setDetail(null);
      setError(null);
      return;
    }

    let cancelled = false;
    async function load() {
      if (loadedReservationIdRef.current !== reservationId) {
        setIsLoading(true);
      }
      setError(null);
      const res = await fetchCalendarEventDetail(tenantId, reservationId!);
      if (cancelled) return;
      if (res.ok && res.data) {
        loadedReservationIdRef.current = reservationId;
        setDetail(res.data);
      } else if (!res.ok) {
        setError(res.error || 'Failed to load reservation details');
      }
      setIsLoading(false);
    }

    load();
    return () => {
      cancelled = true;
    };
  }, [tenantId, reservationId, syncVersion]);

  if (!reservationId) return null;

  const statusStyle = detail
    ? STATUS_STYLES[detail.status] ?? STATUS_STYLES.CONFIRMED
    : STATUS_STYLES.CONFIRMED;

  return (
    <div
      className="fixed inset-0 z-50 flex justify-end bg-black/40 backdrop-blur-[1px]"
      role="dialog"
      aria-modal="true"
      aria-label="Reservation Details"
      onClick={onClose}
    >
      <div
        className="w-full max-w-md bg-white h-full shadow-2xl border-l border-gray-200 flex flex-col"
        onClick={(e) => e.stopPropagation()}
      >
        <div className="px-5 py-4 border-b border-gray-200 flex items-center justify-between bg-gray-50">
          <div>
            <p className="text-[11px] font-semibold uppercase tracking-wide text-gray-500">
              Reservation Details
            </p>
            <h3 className="text-base font-bold text-gray-900">
              {detail?.bookingReference
                ? `Booking ${detail.bookingReference}`
                : detail?.maintenanceReason
                ? 'Maintenance Block'
                : 'Event Inspector'}
            </h3>
          </div>
          <button
            type="button"
            onClick={onClose}
            aria-label="Close drawer"
            className="rounded-lg border border-gray-300 bg-white px-2.5 py-1 text-xs font-semibold text-gray-600 hover:bg-gray-100"
          >
            ✕ Close
          </button>
        </div>

        <div className="flex-1 overflow-y-auto p-5 space-y-5 text-sm">
          {isLoading && (
            <div className="py-12 text-center text-gray-400">Loading reservation details...</div>
          )}

          {error && (
            <div className="rounded-lg border border-red-200 bg-red-50 p-3 text-xs text-red-700">
              {error}
            </div>
          )}

          {!isLoading && detail && (
            <>
              <div className="flex flex-wrap items-center justify-between gap-2">
                <span
                  className={`inline-flex items-center gap-1.5 rounded-full border px-3 py-1 text-xs font-bold ${statusStyle.bg} ${statusStyle.border} ${statusStyle.text}`}
                >
                  <span>{statusStyle.icon}</span>
                  <span>{statusStyle.label}</span>
                </span>
                <span className="rounded-md bg-gray-100 border border-gray-200 px-2.5 py-1 text-xs font-semibold text-gray-700">
                  Source: {SOURCE_LABELS[detail.source] ?? detail.source}
                </span>
              </div>

              <div className="rounded-xl border border-gray-200 bg-gray-50 p-4 space-y-2 text-xs">
                <div className="flex justify-between gap-2">
                  <span className="text-gray-500">Venue</span>
                  <span className="font-semibold text-gray-900 text-right">{detail.venueName}</span>
                </div>
                <div className="flex justify-between gap-2">
                  <span className="text-gray-500">Ground</span>
                  <span className="font-semibold text-gray-900 text-right">
                    {detail.groundName} ({detail.sportName})
                  </span>
                </div>
                <div className="flex justify-between gap-2">
                  <span className="text-gray-500">Date & Time ({detail.venueTimezone})</span>
                  <span className="font-semibold text-gray-900 text-right">
                    {detail.startTime.slice(0, 10)} • {formatTimeInZone(detail.startTime, detail.venueTimezone)} –{' '}
                    {formatTimeInZone(detail.endTime, detail.venueTimezone)} ({detail.durationMinutes} min)
                  </span>
                </div>
                <div className="flex justify-between gap-2">
                  <span className="text-gray-500">Reservation ID</span>
                  <span className="font-mono text-[11px] text-gray-700">{detail.reservationId}</span>
                </div>
                {detail.bookingId && (
                  <>
                    <div className="flex justify-between gap-2">
                      <span className="text-gray-500">Booking Value</span>
                      <span className="font-bold text-gray-900">{formatPaise(detail.pricePaise)}</span>
                    </div>
                    {detail.paymentStatus && (
                      <>
                        <div className="flex justify-between gap-2">
                          <span className="text-gray-500">Payment Status</span>
                          <span className="font-bold text-brand-700">{detail.paymentStatus}</span>
                        </div>
                        <div className="flex justify-between gap-2">
                          <span className="text-gray-500">Collected / Outstanding</span>
                          <span className="font-semibold text-gray-900">
                            {formatPaise(detail.collectedPaise ?? 0)} /{' '}
                            {formatPaise(detail.outstandingPaise ?? 0)}
                          </span>
                        </div>
                      </>
                    )}
                    {detail.externalPlatformName && (
                      <div className="flex justify-between gap-2">
                        <span className="text-gray-500">External Platform</span>
                        <span className="font-semibold text-gray-900">
                          {detail.externalPlatformName} ({detail.externalBookingReference})
                        </span>
                      </div>
                    )}
                  </>
                )}
                {detail.expiresAt && detail.status === 'HELD' && (
                  <div className="flex justify-between gap-2 text-amber-800">
                    <span>Hold Expires At</span>
                    <span className="font-semibold">
                      {formatTimeInZone(detail.expiresAt, detail.venueTimezone)}
                    </span>
                  </div>
                )}
              </div>

              {/* Customer section (authorized owners/managers only) */}
              {detail.bookingId && (
                <div className="rounded-xl border border-gray-200 p-4 space-y-2 text-xs">
                  <h4 className="font-bold text-gray-900 uppercase tracking-wide text-[11px]">
                    Customer Information
                  </h4>
                  {detail.customerName || detail.customerEmail || detail.customerPhone ? (
                    <div className="space-y-1.5">
                      <p>
                        <span className="text-gray-500">Name:</span>{' '}
                        <span className="font-semibold text-gray-900">{detail.customerName}</span>
                        {detail.guestCustomer !== undefined && detail.guestCustomer !== null && (
                          <span className="ml-1.5 rounded bg-gray-100 px-1.5 py-0.5 text-[10px] font-semibold text-gray-700">
                            {detail.guestCustomer ? 'Guest' : 'Registered'}
                          </span>
                        )}
                      </p>
                      {detail.customerPhone && (
                        <p>
                          <span className="text-gray-500">Phone:</span>{' '}
                          <span className="font-semibold text-gray-900">{detail.customerPhone}</span>
                        </p>
                      )}
                      {detail.customerEmail && (
                        <p>
                          <span className="text-gray-500">Email:</span>{' '}
                          <span className="font-semibold text-gray-900">{detail.customerEmail}</span>
                        </p>
                      )}
                    </div>
                  ) : (
                    <p className="text-gray-500 italic">
                      Customer contact details are restricted for your role.
                    </p>
                  )}
                </div>
              )}

              {/* Maintenance details section */}
              {detail.maintenanceReason && (
                <div className="rounded-xl border border-red-200 bg-red-50/50 p-4 space-y-2 text-xs">
                  <h4 className="font-bold text-red-900 uppercase tracking-wide text-[11px]">
                    Maintenance Details
                  </h4>
                  <p>
                    <span className="text-red-700">Reason:</span>{' '}
                    <span className="font-semibold text-red-950">{detail.maintenanceReason}</span>
                  </p>
                  {detail.notes && (
                    <p>
                      <span className="text-red-700">Notes:</span>{' '}
                      <span className="text-red-950">{detail.notes}</span>
                    </p>
                  )}
                  {detail.releasedAt && (
                    <p className="text-gray-700">
                      Released at {new Date(detail.releasedAt).toLocaleString()}
                      {detail.releaseReason ? ` — ${detail.releaseReason}` : ''}
                    </p>
                  )}
                </div>
              )}

              {detail.cancellationReason && (
                <div className="rounded-xl border border-gray-200 bg-gray-50 p-4 space-y-1 text-xs">
                  <h4 className="font-bold text-gray-700 uppercase tracking-wide text-[11px]">
                    Cancellation Info
                  </h4>
                  <p className="text-gray-800">Reason: {detail.cancellationReason}</p>
                  {detail.notes && <p className="text-gray-600">Notes: {detail.notes}</p>}
                </div>
              )}

              <div className="text-[11px] text-gray-500 space-y-1 pt-2 border-t border-gray-100">
                {detail.createdByName && <p>Created by: {detail.createdByName}</p>}
                <p>Created at: {new Date(detail.createdAt).toLocaleString()}</p>
              </div>
            </>
          )}
        </div>

        {/* Action footer */}
        {detail && (detail.bookingId || detail.cancellable || detail.editableMaintenance || detail.releasableMaintenance) && (
          <div className="p-4 border-t border-gray-200 bg-gray-50 flex flex-wrap gap-2">
            {detail.bookingId && (
              <a
                href={`/staff/bookings/${detail.bookingId}?tenantId=${detail.tenantId}`}
                className="flex-1 text-center rounded-lg border border-brand-600 bg-white px-3 py-2.5 text-xs font-semibold text-brand-700 hover:bg-brand-50"
              >
                POS Detail / Receipt
              </a>
            )}
            {detail.cancellable && (
              <button
                type="button"
                onClick={() => onCancelBooking(detail)}
                className="flex-1 rounded-lg bg-red-600 px-4 py-2.5 text-xs font-semibold text-white hover:bg-red-700"
              >
                Cancel Booking
              </button>
            )}
            {detail.editableMaintenance && (
              <button
                type="button"
                onClick={() => onEditMaintenance(detail)}
                className="flex-1 rounded-lg border border-gray-300 bg-white px-4 py-2.5 text-xs font-semibold text-gray-800 hover:bg-gray-100"
              >
                Edit Maintenance
              </button>
            )}
            {detail.releasableMaintenance && (
              <button
                type="button"
                onClick={() => onReleaseMaintenance(detail)}
                className="flex-1 rounded-lg bg-emerald-600 px-4 py-2.5 text-xs font-semibold text-white hover:bg-emerald-700"
              >
                Release Block
              </button>
            )}
          </div>
        )}
      </div>
    </div>
  );
}
