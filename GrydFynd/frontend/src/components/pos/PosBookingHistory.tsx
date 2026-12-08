'use client';

import React, { useState, useEffect, useMemo, useCallback } from 'react';
import Link from 'next/link';
import { useAuth } from '@/hooks/useAuth';
import type { TenantMembership } from '@/types/auth';
import type { AssistedBookingResponse } from '@/types/pos';
import { fetchPosBookings } from '@/lib/api/pos';
import { formatPaise, formatTimeInZone } from '@/lib/calendar/timezone';

export function PosBookingHistory() {
  const { user } = useAuth();
  const memberships: TenantMembership[] = useMemo(
    () =>
      (user?.memberships || []).filter(
        (m) => m.role === 'GROUND_STAFF' || m.role === 'VENUE_MANAGER' || m.role === 'VENUE_OWNER'
      ),
    [user?.memberships]
  );

  const [tenantId, setTenantId] = useState('');
  const [sourceFilter, setSourceFilter] = useState('');
  const [paymentFilter, setPaymentFilter] = useState('');
  const [refQuery, setRefQuery] = useState('');
  const [page, setPage] = useState(0);
  const [bookings, setBookings] = useState<AssistedBookingResponse[]>([]);
  const [totalPages, setTotalPages] = useState(0);
  const [loading, setLoading] = useState(false);

  useEffect(() => {
    if (memberships.length > 0 && !tenantId) {
      setTenantId(memberships[0].tenantId);
    }
  }, [memberships, tenantId]);

  const loadHistory = useCallback(async () => {
    if (!tenantId) return;
    setLoading(true);
    const res = await fetchPosBookings(tenantId, {
      source: sourceFilter || undefined,
      paymentStatus: paymentFilter || undefined,
      bookingReference: refQuery.trim() || undefined,
      page,
      size: 20,
    });
    if (res.ok && res.data) {
      setBookings(res.data.bookings);
      setTotalPages(res.data.totalPages);
    }
    setLoading(false);
  }, [tenantId, sourceFilter, paymentFilter, refQuery, page]);

  useEffect(() => {
    loadHistory();
  }, [loadHistory]);

  return (
    <div className="space-y-4">
      <div className="bg-white rounded-xl border border-gray-200 p-4 flex flex-wrap items-center justify-between gap-3">
        <div>
          <h1 className="text-xl font-bold text-gray-900">Facility POS Booking History</h1>
          <p className="text-xs text-gray-500">All reservations across channels (filtered by your permission scope).</p>
        </div>
        <Link
          href="/staff/pos"
          className="px-4 py-2 rounded-lg bg-brand-600 text-xs font-semibold text-white hover:bg-brand-700"
        >
          + Open POS Terminal
        </Link>
      </div>

      <div className="bg-white rounded-xl border border-gray-200 p-4 flex flex-wrap items-center gap-3 text-xs">
        {memberships.length > 0 && (
          <select
            value={tenantId}
            onChange={(e) => {
              setTenantId(e.target.value);
              setPage(0);
            }}
            className="rounded-lg border border-gray-300 px-2.5 py-1.5"
          >
            {memberships.map((m) => (
              <option key={m.tenantId} value={m.tenantId}>
                {m.businessName}
              </option>
            ))}
          </select>
        )}

        <select
          value={sourceFilter}
          onChange={(e) => {
            setSourceFilter(e.target.value);
            setPage(0);
          }}
          className="rounded-lg border border-gray-300 px-2.5 py-1.5"
        >
          <option value="">All Sources</option>
          <option value="WALK_IN">Walk-in</option>
          <option value="PHONE">Phone</option>
          <option value="WHATSAPP">WhatsApp</option>
          <option value="OWNER_CREATED">Owner Created</option>
          <option value="EXTERNAL">External</option>
          <option value="CUSTOMER_APP">Online App</option>
        </select>

        <select
          value={paymentFilter}
          onChange={(e) => {
            setPaymentFilter(e.target.value);
            setPage(0);
          }}
          className="rounded-lg border border-gray-300 px-2.5 py-1.5"
        >
          <option value="">All Payment States</option>
          <option value="PAID">Paid</option>
          <option value="PARTIALLY_PAID">Partially Paid</option>
          <option value="UNPAID">Unpaid</option>
        </select>

        <input
          type="text"
          value={refQuery}
          onChange={(e) => {
            setRefQuery(e.target.value);
            setPage(0);
          }}
          placeholder="Booking Ref (GF-...)"
          className="rounded-lg border border-gray-300 px-3 py-1.5"
        />
      </div>

      <div className="bg-white rounded-xl border border-gray-200 overflow-hidden shadow-xs">
        {loading ? (
          <p className="p-8 text-center text-xs text-gray-400">Loading bookings...</p>
        ) : bookings.length === 0 ? (
          <p className="p-8 text-center text-xs text-gray-500">No matching bookings found.</p>
        ) : (
          <div className="overflow-x-auto">
            <table className="w-full text-left text-xs">
              <thead className="bg-gray-50 border-b border-gray-200 text-gray-600 uppercase text-[11px]">
                <tr>
                  <th className="px-4 py-3">Reference</th>
                  <th className="px-4 py-3">Slot</th>
                  <th className="px-4 py-3">Ground</th>
                  <th className="px-4 py-3">Customer</th>
                  <th className="px-4 py-3">Source</th>
                  <th className="px-4 py-3">Status</th>
                  <th className="px-4 py-3">Payment</th>
                  <th className="px-4 py-3 text-right">Action</th>
                </tr>
              </thead>
              <tbody className="divide-y divide-gray-100">
                {bookings.map((b) => (
                  <tr key={b.bookingId} className="hover:bg-gray-50">
                    <td className="px-4 py-3 font-mono font-bold text-gray-900">{b.bookingReference}</td>
                    <td className="px-4 py-3">
                      <div className="font-semibold text-gray-900">{b.localStartTime.slice(0, 10)}</div>
                      <div className="text-gray-500">
                        {formatTimeInZone(b.startTime, b.venueTimezone)} –{' '}
                        {formatTimeInZone(b.endTime, b.venueTimezone)}
                      </div>
                    </td>
                    <td className="px-4 py-3">
                      <div className="font-medium text-gray-900">{b.groundName}</div>
                      <div className="text-gray-500">{b.venueName}</div>
                    </td>
                    <td className="px-4 py-3">
                      <div className="font-medium text-gray-900">{b.customerName || 'Guest'}</div>
                      <div className="text-gray-500">{b.guestCustomer ? 'Guest' : 'Registered'}</div>
                    </td>
                    <td className="px-4 py-3 font-semibold text-gray-700">{b.bookingSource}</td>
                    <td className="px-4 py-3 font-semibold text-gray-800">{b.reservationStatus}</td>
                    <td className="px-4 py-3">
                      <span
                        className={`inline-block rounded-full px-2 py-0.5 text-[10px] font-bold ${
                          b.paymentStatus === 'PAID'
                            ? 'bg-emerald-100 text-emerald-800'
                            : b.paymentStatus === 'PARTIALLY_PAID'
                            ? 'bg-blue-100 text-blue-800'
                            : 'bg-amber-100 text-amber-800'
                        }`}
                      >
                        {b.paymentStatus}
                      </span>
                      <div className="text-[11px] text-gray-500 mt-0.5">
                        {formatPaise(b.collectedPaise)} / {formatPaise(b.priceSnapshotPaise)}
                      </div>
                    </td>
                    <td className="px-4 py-3 text-right">
                      <Link
                        href={`/staff/bookings/${b.bookingId}?tenantId=${b.tenantId}`}
                        className="font-semibold text-brand-700 hover:underline"
                      >
                        Inspect / Collect
                      </Link>
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        )}
      </div>

      {totalPages > 1 && (
        <div className="flex justify-end gap-2 text-xs">
          <button
            type="button"
            disabled={page === 0}
            onClick={() => setPage((p) => p - 1)}
            className="px-3 py-1.5 rounded border border-gray-300 bg-white disabled:opacity-50"
          >
            Previous
          </button>
          <button
            type="button"
            disabled={page + 1 >= totalPages}
            onClick={() => setPage((p) => p + 1)}
            className="px-3 py-1.5 rounded border border-gray-300 bg-white disabled:opacity-50"
          >
            Next
          </button>
        </div>
      )}
    </div>
  );
}
