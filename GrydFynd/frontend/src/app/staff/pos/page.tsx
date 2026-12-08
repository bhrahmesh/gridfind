'use client';

import React from 'react';
import { ProtectedRoute } from '@/components/auth/ProtectedRoute';
import Header from '@/components/ui/Header';
import Footer from '@/components/ui/Footer';
import { PosWorkspace } from '@/components/pos/PosWorkspace';

export default function StaffPosPage() {
  return (
    <ProtectedRoute allowedRoles={['GROUND_STAFF', 'VENUE_MANAGER', 'VENUE_OWNER', 'PLATFORM_ADMIN']}>
      <div className="min-h-screen flex flex-col bg-gray-50">
        <Header />
        <main className="flex-grow max-w-7xl w-full mx-auto px-4 sm:px-6 lg:px-8 py-6">
          <PosWorkspace />
        </main>
        <Footer />
      </div>
    </ProtectedRoute>
  );
}
