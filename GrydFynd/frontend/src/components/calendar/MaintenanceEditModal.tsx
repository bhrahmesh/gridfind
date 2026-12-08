'use client';

import React, { useState, useEffect, useMemo } from 'react';
import { releaseMaintenanceBlock, updateMaintenanceBlock } from '@/lib/api/maintenance';
import type { CalendarEventDetail } from '@/types/calendar';
import { getVenueLocalDateAndMinutes, toVenueIsoDateTime } from '@/lib/calendar/timezone';

function minutesToHHmm(mins: number): string {
  const h = Math.floor(mins / 60);
  const m = mins % 60;
  return `${String(h).padStart(2, '0')}:${String(m).padStart(2, '0')}`;
}

interface MaintenanceEditModalProps {
  mode: 'edit' | 'release' | null;
  detail: CalendarEventDetail | null;
  externalChanged?: boolean;
  onClose: () => void;
  onUpdated: () => void;
}

export function MaintenanceEditModal({
  mode,
  detail,
  externalChanged = false,
  onClose,
  onUpdated,
}: MaintenanceEditModalProps) {
  const [dateStr, setDateStr] = useState('');
  const [startTime, setStartTime] = useState('');
  const [endTime, setEndTime] = useState('');
  const [reason, setReason] = useState('');
  const [notes, setNotes] = useState('');
  const [releaseReason, setReleaseReason] = useState('');
  const [isSubmitting, setIsSubmitting] = useState(false);
  const [error, setError] = useState<string | null>(null);

  useEffect(() => {
    if (mode && detail) {
      const startLocal = getVenueLocalDateAndMinutes(detail.startTime, detail.venueTimezone);
      const endLocal = getVenueLocalDateAndMinutes(detail.endTime, detail.venueTimezone);
      setDateStr(startLocal.dateStr);
      setStartTime(minutesToHHmm(startLocal.minutesFromMidnight));
      setEndTime(minutesToHHmm(endLocal.minutesFromMidnight));
      setReason(detail.maintenanceReason || '');
      setNotes(detail.notes || '');
      setReleaseReason('');
      setError(null);
      setIsSubmitting(false);
    }
  }, [mode, detail]);

  const durationMinutes = useMemo(() => {
    if (!startTime || !endTime) return 0;
    const [sh, sm] = startTime.split(':').map(Number);
    const [eh, em] = endTime.split(':').map(Number);
    return (eh * 60 + em) - (sh * 60 + sm);
  }, [startTime, endTime]);

  if (!mode || !detail) return null;

  const handleSaveEdit = async (e: React.FormEvent) => {
    e.preventDefault();
    if (isSubmitting) return;
    if (durationMinutes <= 0) {
      setError('End time must be strictly after start time.');
      return;
    }
    setIsSubmitting(true);
    setError(null);

    const res = await updateMaintenanceBlock(detail.reservationId, {
      startTime: toVenueIsoDateTime(dateStr, startTime, detail.venueTimezone),
      endTime: toVenueIsoDateTime(dateStr, endTime, detail.venueTimezone),
      reason: reason.trim(),
      notes: notes.trim(),
    });

    if (res.ok) {
      setIsSubmitting(false);
      onUpdated();
      onClose();
    } else {
      setError(
        res.status === 409
          ? `Conflict: ${res.error}. Original maintenance interval was preserved.`
          : res.error || 'Failed to update maintenance block.'
      );
      setIsSubmitting(false);
    }
  };

  const handleConfirmRelease = async () => {
    if (isSubmitting) return;
    setIsSubmitting(true);
    setError(null);

    const res = await releaseMaintenanceBlock(detail.reservationId, releaseReason.trim() || undefined);
    if (res.ok) {
      setIsSubmitting(false);
      onUpdated();
      onClose();
    } else {
      setError(res.error || 'Failed to release maintenance block.');
      setIsSubmitting(false);
    }
  };

  return (
    <div
      className="fixed inset-0 z-50 flex items-center justify-center bg-black/50 p-4"
      role="dialog"
      aria-modal="true"
      aria-label={mode === 'edit' ? 'Edit Maintenance Block' : 'Release Maintenance Block'}
    >
      <div className="w-full max-w-md rounded-2xl bg-white p-6 shadow-xl border border-gray-200">
        {mode === 'release' ? (
          <>
            <h3 className="text-lg font-bold text-gray-900">Release Maintenance Block?</h3>
            <p className="text-xs text-gray-600 mt-1 mb-4">
              Releasing <span className="font-semibold">{detail.maintenanceReason}</span> on{' '}
              <span className="font-semibold">{detail.groundName}</span> will immediately restore slot availability for booking.
            </p>
            {error && (
              <div className="mb-3 rounded-lg border border-red-200 bg-red-50 p-3 text-xs text-red-800">
                {error}
              </div>
            )}
            <label className="block text-xs font-semibold text-gray-700 mb-1">
              Release Reason (optional)
            </label>
            <input
              type="text"
              placeholder="e.g. Repairs completed early"
              value={releaseReason}
              onChange={(e) => setReleaseReason(e.target.value)}
              className="w-full rounded-lg border border-gray-300 px-3 py-2 text-sm focus:border-brand-500 focus:outline-none"
            />
            <div className="mt-5 flex gap-3">
              <button
                type="button"
                onClick={onClose}
                disabled={isSubmitting}
                className="flex-1 rounded-lg border border-gray-300 py-2.5 text-xs font-semibold text-gray-700 hover:bg-gray-50"
              >
                Keep Blocked
              </button>
              <button
                type="button"
                onClick={handleConfirmRelease}
                disabled={isSubmitting}
                className="flex-1 rounded-lg bg-emerald-600 py-2.5 text-xs font-semibold text-white hover:bg-emerald-700 disabled:opacity-50"
              >
                {isSubmitting ? 'Releasing...' : 'Yes, Release Slot'}
              </button>
            </div>
          </>
        ) : (
          <>
            <h3 className="text-lg font-bold text-gray-900 mb-1">Edit Maintenance Block</h3>
            <p className="text-xs text-gray-500 mb-4">
              {detail.groundName} • Timezone: {detail.venueTimezone}
            </p>
            {externalChanged && (
              <div className="mb-3 rounded-lg border border-amber-300 bg-amber-50 p-3 text-xs font-medium text-amber-900">
                Heads up: Calendar data for this reservation was updated in the background. Review your changes before saving.
              </div>
            )}
            {error && (
              <div className="mb-4 rounded-lg border border-red-200 bg-red-50 p-3 text-xs text-red-800">
                {error}
              </div>
            )}
            <form onSubmit={handleSaveEdit} className="space-y-4 text-sm">
              <div className="grid grid-cols-3 gap-3">
                <div>
                  <label className="block text-xs font-semibold text-gray-700 mb-1">Date</label>
                  <input
                    type="date"
                    required
                    value={dateStr}
                    onChange={(e) => setDateStr(e.target.value)}
                    className="w-full rounded-lg border border-gray-300 px-2.5 py-2 text-xs"
                  />
                </div>
                <div>
                  <label className="block text-xs font-semibold text-gray-700 mb-1">Start</label>
                  <input
                    type="time"
                    required
                    value={startTime}
                    onChange={(e) => setStartTime(e.target.value)}
                    className="w-full rounded-lg border border-gray-300 px-2.5 py-2 text-xs"
                  />
                </div>
                <div>
                  <label className="block text-xs font-semibold text-gray-700 mb-1">End</label>
                  <input
                    type="time"
                    required
                    value={endTime}
                    onChange={(e) => setEndTime(e.target.value)}
                    className="w-full rounded-lg border border-gray-300 px-2.5 py-2 text-xs"
                  />
                </div>
              </div>
              <div>
                <label className="block text-xs font-semibold text-gray-700 mb-1">Reason *</label>
                <input
                  type="text"
                  required
                  value={reason}
                  onChange={(e) => setReason(e.target.value)}
                  className="w-full rounded-lg border border-gray-300 px-3 py-2 text-sm"
                />
              </div>
              <div>
                <label className="block text-xs font-semibold text-gray-700 mb-1">Notes</label>
                <textarea
                  rows={2}
                  value={notes}
                  onChange={(e) => setNotes(e.target.value)}
                  className="w-full rounded-lg border border-gray-300 px-3 py-2 text-sm resize-none"
                />
              </div>
              <div className="flex gap-3 pt-2">
                <button
                  type="button"
                  onClick={onClose}
                  disabled={isSubmitting}
                  className="flex-1 rounded-lg border border-gray-300 py-2.5 text-xs font-semibold text-gray-700 hover:bg-gray-50"
                >
                  Cancel
                </button>
                <button
                  type="submit"
                  disabled={isSubmitting}
                  className="flex-1 rounded-lg bg-brand-600 py-2.5 text-xs font-semibold text-white hover:bg-brand-700 disabled:opacity-50"
                >
                  {isSubmitting ? 'Updating...' : 'Save Changes'}
                </button>
              </div>
            </form>
          </>
        )}
      </div>
    </div>
  );
}
