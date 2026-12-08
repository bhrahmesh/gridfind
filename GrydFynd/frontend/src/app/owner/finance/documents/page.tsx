'use client';

import React, { useCallback, useEffect, useMemo, useState } from 'react';
import { ProtectedRoute } from '@/components/auth/ProtectedRoute';
import { useAuth } from '@/hooks/useAuth';
import Header from '@/components/ui/Header';
import Footer from '@/components/ui/Footer';
import { FinanceSubNav } from '@/components/finance/FinanceSubNav';
import { downloadFinancialDocumentPdf, fetchLedgerAccounts, fetchTenantFinancialDocuments, retryFinancialDocument } from '@/lib/api/financial';
import type { FinancialDocumentDto } from '@/types/financial';
import type { TenantMembership } from '@/types/auth';
import { formatPaise } from '@/lib/calendar/timezone';

function OwnerDocumentsContent() {
  const { user } = useAuth();
  const memberships: TenantMembership[] = useMemo(
    () => (user?.memberships || []).filter((m) => ['VENUE_OWNER', 'FINANCE_MANAGER'].includes(m.role)),
    [user?.memberships]
  );
  const canRetry =
    user?.globalRoles?.includes('PLATFORM_ADMIN') ||
    user?.globalRoles?.includes('FINANCE_MANAGER') ||
    user?.memberships?.some((m: TenantMembership) => m.role === 'FINANCE_MANAGER');

  const [tenantOptions, setTenantOptions] = useState<{ tenantId: string; tenantName: string }[]>([]);
  const [selectedTenantId, setSelectedTenantId] = useState('');
  const [docs, setDocs] = useState<FinancialDocumentDto[]>([]);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);

  useEffect(() => {
    async function resolveTenants() {
      if (memberships.length > 0) {
        setTenantOptions(memberships.map((m) => ({ tenantId: m.tenantId, tenantName: m.businessName })));
        setSelectedTenantId((prev) => prev || memberships[0].tenantId);
      } else if (user?.globalRoles?.includes('PLATFORM_ADMIN') || user?.globalRoles?.includes('FINANCE_MANAGER')) {
        const res = await fetchLedgerAccounts();
        if (res.ok && res.data.length > 0) {
          const map = new Map<string, string>();
          for (const a of res.data) {
            if (a.tenantId && !map.has(a.tenantId)) {
              const namePart = a.accountName.includes('—') ? a.accountName.split('—')[1].trim() : a.tenantId;
              map.set(a.tenantId, namePart);
            }
          }
          const opts = Array.from(map.entries()).map(([tenantId, tenantName]) => ({ tenantId, tenantName }));
          setTenantOptions(opts);
          if (opts.length > 0) {
            setSelectedTenantId((prev) => prev || opts[0].tenantId);
          } else {
            setLoading(false);
          }
        } else {
          setLoading(false);
        }
      } else {
        setLoading(false);
      }
    }
    if (user) resolveTenants();
  }, [user, memberships]);

  const loadDocs = useCallback(async () => {
    if (!selectedTenantId) return;
    setLoading(true);
    setError(null);
    const res = await fetchTenantFinancialDocuments(selectedTenantId, { size: 50 });
    if (res.ok) setDocs(res.data.content);
    else setError(res.error);
    setLoading(false);
  }, [selectedTenantId]);

  useEffect(() => {
    loadDocs();
  }, [loadDocs]);

  return (
    <div className="flex min-h-screen flex-col bg-gray-50">
      <Header />
      <main className="flex-1 py-8">
        <div className="max-w-7xl mx-auto px-4 sm:px-6 lg:px-8">
          <div className="flex items-center justify-between flex-wrap gap-4 mb-5">
            <div>
              <h1 className="text-2xl font-extrabold text-gray-900">Financial Documents & Receipts</h1>
              <p className="text-sm text-gray-500">
                Sequential non-tax receipts and commission/settlement statements
              </p>
            </div>
            {tenantOptions.length > 0 && (
              <select
                value={selectedTenantId}
                onChange={(e) => setSelectedTenantId(e.target.value)}
                className="rounded-lg border border-gray-300 bg-white px-3 py-2 text-sm font-medium text-gray-800"
              >
                {tenantOptions.map((t) => (
                  <option key={t.tenantId} value={t.tenantId}>
                    {t.tenantName}
                  </option>
                ))}
              </select>
            )}
          </div>

          <FinanceSubNav />

          {error && <div className="mb-4 rounded-xl border border-red-200 bg-red-50 p-3 text-xs text-red-700">{error}</div>}

          <div className="rounded-xl border border-gray-200 bg-white p-5 shadow-sm">
            {loading ? (
              <div className="h-40 bg-gray-100 animate-pulse rounded-lg" />
            ) : docs.length === 0 ? (
              <p className="text-xs text-gray-500">No financial documents generated for this tenant yet.</p>
            ) : (
              <div className="overflow-x-auto">
                <table className="min-w-full text-xs">
                  <thead className="bg-gray-50 text-gray-600">
                    <tr>
                      <th className="px-3 py-2 text-left">Document #</th>
                      <th className="px-3 py-2 text-left">Type</th>
                      <th className="px-3 py-2 text-left">Classification</th>
                      <th className="px-3 py-2 text-left">Status</th>
                      <th className="px-3 py-2 text-right">Amount</th>
                      <th className="px-3 py-2 text-right">Actions</th>
                    </tr>
                  </thead>
                  <tbody className="divide-y divide-gray-100">
                    {docs.map((d) => (
                      <tr key={d.id}>
                        <td className="px-3 py-2 font-mono font-semibold">{d.documentNumber}</td>
                        <td className="px-3 py-2">{d.documentType}</td>
                        <td className="px-3 py-2">{d.verificationLabel}</td>
                        <td className="px-3 py-2 font-semibold">{d.documentStatus}</td>
                        <td className="px-3 py-2 text-right">{formatPaise(d.totalAmountPaise)}</td>
                        <td className="px-3 py-2 text-right space-x-2">
                          {d.documentStatus === 'GENERATED' && (
                            <button
                              type="button"
                              onClick={async () => {
                                const r = await downloadFinancialDocumentPdf(d.id, d.documentNumber);
                                if (!r.ok) setError(r.error);
                              }}
                              className="text-brand-600 font-semibold hover:underline"
                            >
                              Download PDF
                            </button>
                          )}
                          {canRetry && d.documentStatus === 'FAILED' && (
                            <button
                              type="button"
                              onClick={async () => {
                                const r = await retryFinancialDocument(d.id);
                                if (r.ok) await loadDocs();
                                else setError(r.error);
                              }}
                              className="text-amber-700 font-semibold hover:underline"
                            >
                              Retry Generation
                            </button>
                          )}
                        </td>
                      </tr>
                    ))}
                  </tbody>
                </table>
              </div>
            )}
          </div>
        </div>
      </main>
      <Footer />
    </div>
  );
}

export default function OwnerFinancialDocumentsPage() {
  return (
    <ProtectedRoute allowedRoles={['VENUE_OWNER', 'FINANCE_MANAGER', 'PLATFORM_ADMIN']}>
      <OwnerDocumentsContent />
    </ProtectedRoute>
  );
}
