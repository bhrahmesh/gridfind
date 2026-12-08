'use client';

import React, { useEffect, useState, useCallback } from 'react';
import Link from 'next/link';
import { useParams } from 'next/navigation';
import { ProtectedRoute } from '@/components/auth/ProtectedRoute';
import { fetchVenue } from '@/lib/api/venues';
import { fetchVenueGrounds } from '@/lib/api/grounds';
import { fetchGroundAvailability } from '@/lib/api/availability';
import { Venue, Ground } from '@/types/venue';
import { GroundAvailabilityResponse } from '@/types/availability';
import Header from '@/components/ui/Header';
import Footer from '@/components/ui/Footer';
import { AvailabilityGrid } from '@/components/availability/AvailabilityGrid';
import { AvailabilityLegend } from '@/components/availability/AvailabilityLegend';
import { DateSelector } from '@/components/availability/DateSelector';

function OwnerAvailabilityContent() {
  const params = useParams();
  const venueId = params.venueId as string;

  const [venue, setVenue] = useState<Venue | null>(null);
  const [grounds, setGrounds] = useState<Ground[]>([]);
  const [selectedGroundId, setSelectedGroundId] = useState<string>('');
  const [selectedDate, setSelectedDate] = useState<Date>(new Date());
  const [availability, setAvailability] = useState<GroundAvailabilityResponse | null>(null);
  const [isLoading, setIsLoading] = useState(true);
  const [isSlotLoading, setIsSlotLoading] = useState(false);
  const [error, setError] = useState<string | null>(null);

  // Load venue and its grounds
  useEffect(() => {
    async function init() {
      setIsLoading(true);
      const [venueRes, groundsRes] = await Promise.all([
        fetchVenue(venueId),
        fetchVenueGrounds(venueId),
      ]);

      if (venueRes.ok && venueRes.data) {
        setVenue(venueRes.data);
      }
      if (groundsRes.ok && groundsRes.data) {
        setGrounds(groundsRes.data);
        if (groundsRes.data.length > 0) {
          setSelectedGroundId(groundsRes.data[0].id);
        }
      }
      setIsLoading(false);
    }
    if (venueId) {
      init();
    }
  }, [venueId]);

  // Format date to YYYY-MM-DD
  const formatDateParam = (d: Date): string => {
    const year = d.getFullYear();
    const month = String(d.getMonth() + 1).padStart(2, '0');
    const day = String(d.getDate()).padStart(2, '0');
    return `${year}-${month}-${day}`;
  };

  // Load availability when ground or date changes
  const loadAvailability = useCallback(async () => {
    if (!selectedGroundId) return;
    setIsSlotLoading(true);
    setError(null);
    const dateStr = formatDateParam(selectedDate);
    const res = await fetchGroundAvailability(selectedGroundId, dateStr);
    if (res.ok && res.data) {
      setAvailability(res.data);
    } else if (!res.ok) {
      setError(res.error || 'Failed to load availability');
      setAvailability(null);
    }
    setIsSlotLoading(false);
  }, [selectedGroundId, selectedDate]);

  useEffect(() => {
    loadAvailability();
  }, [loadAvailability]);

  return (
    <div className="flex min-h-screen flex-col bg-gray-50">
      <Header />
      <main className="flex-1 py-8">
        <div className="mx-auto max-w-7xl px-4 sm:px-6 lg:px-8">
          {/* Breadcrumbs */}
          <div className="mb-6 flex items-center gap-2 text-sm text-gray-500">
            <Link href="/owner/dashboard" className="hover:text-gray-700">Dashboard</Link>
            <span>/</span>
            <Link href="/owner/venues" className="hover:text-gray-700">Venues</Link>
            <span>/</span>
            <Link href={`/owner/venues/${venueId}`} className="hover:text-gray-700">{venue?.name ?? 'Venue'}</Link>
            <span>/</span>
            <span className="font-semibold text-gray-900">Availability Preview</span>
          </div>

          <div className="mb-6 flex flex-col gap-4 sm:flex-row sm:items-center sm:justify-between">
            <div>
              <h1 className="text-2xl font-bold text-gray-900">
                {venue?.name} — Availability Preview
              </h1>
              <p className="mt-1 text-sm text-gray-600">
                Live calendar and inventory preview showing calculated pricing and slot states.
              </p>
            </div>
            <div className="flex items-center gap-3">
              <Link
                href={`/owner/venues/${venueId}`}
                className="rounded-lg border border-gray-300 bg-white px-4 py-2 text-sm font-medium text-gray-700 hover:bg-gray-50"
              >
                Back to Venue
              </Link>
            </div>
          </div>

          {isLoading ? (
            <div className="rounded-xl border border-gray-200 bg-white p-8 text-center text-gray-500 shadow-sm">
              Loading venue and grounds...
            </div>
          ) : grounds.length === 0 ? (
            <div className="rounded-xl border border-gray-200 bg-white p-8 text-center text-gray-500 shadow-sm">
              <p className="text-base font-medium text-gray-700">No grounds configured yet.</p>
              <p className="mt-1 text-sm text-gray-500">Add at least one ground to preview availability.</p>
              <Link
                href={`/owner/venues/${venueId}/grounds/new`}
                className="mt-4 inline-block rounded-lg bg-green-600 px-4 py-2 text-sm font-medium text-white hover:bg-green-700"
              >
                + Add Ground
              </Link>
            </div>
          ) : (
            <div className="space-y-6">
              {/* Controls bar */}
              <div className="flex flex-col gap-4 rounded-xl border border-gray-200 bg-white p-5 shadow-sm md:flex-row md:items-center md:justify-between">
                {/* Ground selector */}
                <div className="flex items-center gap-3">
                  <label htmlFor="groundSelect" className="text-sm font-semibold text-gray-700">
                    Ground:
                  </label>
                  <select
                    id="groundSelect"
                    value={selectedGroundId}
                    onChange={(e) => setSelectedGroundId(e.target.value)}
                    className="rounded-lg border border-gray-300 px-3 py-2 text-sm font-medium text-gray-800 focus:border-green-500 focus:outline-none focus:ring-1 focus:ring-green-500"
                  >
                    {grounds.map((g) => (
                      <option key={g.id} value={g.id}>
                        {g.name} ({g.sport?.name ?? 'Sport'} • {g.groundStatus})
                      </option>
                    ))}
                  </select>
                </div>

                {/* Date navigation */}
                <DateSelector
                  date={selectedDate}
                  onChange={(d) => setSelectedDate(d)}
                />

                {/* Refresh */}
                <button
                  onClick={loadAvailability}
                  disabled={isSlotLoading}
                  className="rounded-lg border border-gray-300 bg-gray-50 px-3 py-2 text-sm font-medium text-gray-700 hover:bg-gray-100 disabled:opacity-50"
                >
                  {isSlotLoading ? 'Refreshing...' : '🔄 Refresh'}
                </button>
              </div>

              {/* Legend */}
              <div className="rounded-xl border border-gray-200 bg-white p-4 shadow-sm">
                <AvailabilityLegend />
              </div>

              {/* Availability grid or error */}
              <div className="rounded-xl border border-gray-200 bg-white p-6 shadow-sm">
                {isSlotLoading ? (
                  <div className="py-12 text-center text-gray-500">
                    <div className="mx-auto h-8 w-8 animate-spin rounded-full border-4 border-green-600 border-t-transparent mb-3" />
                    Calculating slots & pricing...
                  </div>
                ) : error ? (
                  <div className="rounded-lg border border-red-200 bg-red-50 p-4 text-center text-sm text-red-700">
                    {error}
                  </div>
                ) : availability ? (
                  <div>
                    <div className="mb-4 flex flex-wrap items-center justify-between gap-2 border-b border-gray-100 pb-3">
                      <div>
                        <h2 className="text-lg font-bold text-gray-900">{availability.groundName}</h2>
                        <p className="text-xs text-gray-500">
                          Timezone: {availability.timezone} • Slot Duration: {availability.slotDurationMinutes} min
                        </p>
                      </div>
                      <div className="text-right">
                        <span className="text-sm font-bold text-green-700">
                          {availability.availableSlots}
                        </span>
                        <span className="text-sm text-gray-500"> / {availability.totalSlots} Slots Available</span>
                      </div>
                    </div>
                    <AvailabilityGrid availability={availability} />
                  </div>
                ) : null}
              </div>
            </div>
          )}
        </div>
      </main>
      <Footer />
    </div>
  );
}

export default function OwnerAvailabilityPage() {
  return (
    <ProtectedRoute allowedRoles={['VENUE_OWNER', 'VENUE_MANAGER']}>
      <OwnerAvailabilityContent />
    </ProtectedRoute>
  );
}
