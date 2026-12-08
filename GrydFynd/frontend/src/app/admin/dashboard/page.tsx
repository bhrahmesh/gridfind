'use client';

import React from 'react';
import Link from 'next/link';
import { ProtectedRoute } from '@/components/auth/ProtectedRoute';
import { useAuth } from '@/hooks/useAuth';
import Header from '@/components/ui/Header';
import Footer from '@/components/ui/Footer';

function AdminDashboardContent() {
  const { user } = useAuth();

  return (
    <div className="min-h-screen flex flex-col bg-gray-50">
      <Header />
      <main className="flex-grow max-w-5xl w-full mx-auto px-4 py-8">
        <div className="mb-6 flex items-center justify-between">
          <div>
            <span className="px-2.5 py-0.5 rounded-full text-xs font-semibold bg-purple-100 text-purple-800">
              Platform Governance
            </span>
            <h1 className="text-2xl font-bold text-gray-900 mt-1">GrydFynd Platform Administration</h1>
            <p className="text-xs text-gray-500">
              Admin: {user?.fullName} ({user?.email})
            </p>
          </div>
          <Link
            href="/account"
            className="px-3.5 py-2 text-xs font-medium text-gray-600 bg-white border border-gray-300 rounded-lg hover:bg-gray-50"
          >
            My Account
          </Link>
        </div>

        <div className="grid grid-cols-1 sm:grid-cols-3 gap-6 mb-8">
          <div className="bg-white p-5 rounded-xl border border-gray-200 shadow-sm">
            <span className="text-xs font-semibold text-gray-400 uppercase">Total Roles</span>
            <p className="text-2xl font-bold text-gray-900 mt-1">9 Seeded</p>
            <span className="text-[11px] text-gray-500">Platform & Tenant Roles</span>
          </div>

          <div className="bg-white p-5 rounded-xl border border-gray-200 shadow-sm">
            <span className="text-xs font-semibold text-gray-400 uppercase">Tenant Isolation</span>
            <p className="text-2xl font-bold text-emerald-600 mt-1">Strict RBAC</p>
            <span className="text-[11px] text-gray-500">Cross-tenant queries blocked</span>
          </div>

          <div className="bg-white p-5 rounded-xl border border-gray-200 shadow-sm">
            <span className="text-xs font-semibold text-gray-400 uppercase">Token Security</span>
            <p className="text-2xl font-bold text-brand-600 mt-1">HMAC-SHA256</p>
            <span className="text-[11px] text-gray-500">15m Access / 7d Hashed Refresh</span>
          </div>
        </div>

        <div className="bg-white p-6 rounded-xl border border-gray-200 shadow-sm">
          <h2 className="text-base font-semibold text-gray-900 mb-2">Phase 2 Verification Complete</h2>
          <p className="text-sm text-gray-600">
            The platform foundation enforces role-based access control across all global and tenant tiers.
            Only authorized platform admins have access to cross-facility moderation and compliance logs.
          </p>
        </div>
      </main>
      <Footer />
    </div>
  );
}

export default function AdminDashboardPage() {
  return (
    <ProtectedRoute allowedRoles={['PLATFORM_ADMIN']}>
      <AdminDashboardContent />
    </ProtectedRoute>
  );
}
