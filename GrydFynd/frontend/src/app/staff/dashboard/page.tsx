'use client';

import React, { useEffect, useState } from 'react';
import Link from 'next/link';
import { ProtectedRoute } from '@/components/auth/ProtectedRoute';
import { useAuth } from '@/hooks/useAuth';
import { TenantMembership } from '@/types/auth';
import Header from '@/components/ui/Header';
import Footer from '@/components/ui/Footer';
import { PosDailySummary } from '@/components/pos/PosDailySummary';
import { fetchPosDailySummary } from '@/lib/api/pos';
import type { PosDailySummaryResponse } from '@/types/pos';

function StaffDashboardContent() {
  const { user } = useAuth();
  const staffMembership = user?.memberships?.find(
    (m: TenantMembership) =>
      m.role === 'GROUND_STAFF' || m.role === 'VENUE_MANAGER' || m.role === 'VENUE_OWNER'
  );
  const [summary, setSummary] = useState<PosDailySummaryResponse | null>(null);
  const [loadingSummary, setLoadingSummary] = useState(false);

  useEffect(() => {
    if (!staffMembership?.tenantId) return;
    setLoadingSummary(true);
    fetchPosDailySummary(staffMembership.tenantId).then((res) => {
      if (res.ok && res.data) {
        setSummary(res.data);
      }
      setLoadingSummary(false);
    });
  }, [staffMembership?.tenantId]);

  return (
    <div className="min-h-screen flex flex-col bg-gray-50">
      <Header />
      <main className="flex-grow max-w-6xl w-full mx-auto px-4 py-8 space-y-6">
        <div className="flex flex-wrap items-center justify-between gap-4">
          <div>
            <span className="px-2.5 py-0.5 rounded-full text-xs font-semibold bg-amber-100 text-amber-800">
              Staff Ground Terminal (POS)
            </span>
            <h1 className="text-2xl font-bold text-gray-900 mt-1">
              {staffMembership?.businessName || 'Ground Operations Terminal'}
            </h1>
            <p className="text-xs text-gray-500">
              Logged in as: {user?.fullName} ({staffMembership?.role || 'Staff'})
            </p>
          </div>
          <div className="flex items-center gap-2.5">
            <Link
              href="/staff/pos"
              className="px-4 py-2 rounded-lg bg-brand-600 text-xs font-semibold text-white hover:bg-brand-700"
            >
              + Open POS Booking
            </Link>
            <Link
              href="/account"
              className="px-3.5 py-2 text-xs font-medium text-gray-600 bg-white border border-gray-300 rounded-lg hover:bg-gray-50"
            >
              My Account
            </Link>
          </div>
        </div>

        <div className="grid grid-cols-1 sm:grid-cols-3 gap-4">
          <Link
            href="/staff/pos"
            className="bg-white p-5 rounded-xl border border-gray-200 hover:border-brand-500 shadow-xs transition block"
          >
            <h2 className="text-base font-bold text-gray-900">1. Quick Walk-In / Phone POS</h2>
            <p className="text-xs text-gray-600 mt-1">
              Acquire confirmed reservations across Walk-In, Phone, WhatsApp, and manual External sources.
            </p>
          </Link>
          <Link
            href="/staff/bookings"
            className="bg-white p-5 rounded-xl border border-gray-200 hover:border-brand-500 shadow-xs transition block"
          >
            <h2 className="text-base font-bold text-gray-900">2. Booking History & Receipts</h2>
            <p className="text-xs text-gray-600 mt-1">
              Search facility bookings, inspect balances, collect Cash/UPI balances, and print acknowledgements.
            </p>
          </Link>
          <Link
            href="/staff/calendar"
            className="bg-white p-5 rounded-xl border border-gray-200 hover:border-brand-500 shadow-xs transition block"
          >
            <h2 className="text-base font-bold text-gray-900">3. Live Ground Calendar</h2>
            <p className="text-xs text-gray-600 mt-1">
              View real-time synchronized multi-ground bookings, holds, and maintenance blocks.
            </p>
          </Link>
        </div>

        <PosDailySummary summary={summary} isLoading={loadingSummary} />
      </main>
      <Footer />
    </div>
  );
}

export default function StaffDashboardPage() {
  return (
    <ProtectedRoute allowedRoles={['GROUND_STAFF', 'VENUE_MANAGER', 'VENUE_OWNER', 'PLATFORM_ADMIN']}>
      <StaffDashboardContent />
    </ProtectedRoute>
  );
}
