'use client';

import React, { useEffect, useMemo, useState, useCallback } from 'react';
import { ProtectedRoute } from '@/components/auth/ProtectedRoute';
import { useAuth } from '@/hooks/useAuth';
import Header from '@/components/ui/Header';
import Footer from '@/components/ui/Footer';
import { FinanceSubNav } from '@/components/finance/FinanceSubNav';
import {
  fetchOwnerBalances,
  fetchTenantCommissionPolicies,
  fetchTenantCommissionStatements,
  generateCommissionStatementDoc,
  downloadFinancialDocumentPdf,
  fetchLedgerAccounts,
} from '@/lib/api/financial';
import type { CommissionPolicyDto, CommissionSnapshotDto, OwnerBalanceSummary } from '@/types/financial';
import type { TenantMembership } from '@/types/auth';
import { formatPaise } from '@/lib/calendar/timezone';

function OwnerFinanceSummaryContent() {
  const { user } = useAuth();
  const memberships: TenantMembership[] = useMemo(
    () =>
      (user?.memberships || []).filter((m) =>
        ['VENUE_OWNER', 'FINANCE_MANAGER'].includes(m.role)
      ),
    [user?.memberships]
  );

  const [tenantOptions, setTenantOptions] = useState<{ tenantId: string; tenantName: string }[]>([]);
  const [selectedTenantId, setSelectedTenantId] = useState('');
  const [summary, setSummary] = useState<OwnerBalanceSummary | null>(null);
  const [policies, setPolicies] = useState<CommissionPolicyDto[]>([]);
  const [snapshots, setSnapshots] = useState<CommissionSnapshotDto[]>([]);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);
  const [notice, setNotice] = useState<string | null>(null);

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

  const loadData = useCallback(async () => {
    if (!selectedTenantId) return;
    setLoading(true);
    setError(null);
    const [bRes, pRes, sRes] = await Promise.all([
      fetchOwnerBalances(selectedTenantId),
      fetchTenantCommissionPolicies(selectedTenantId),
      fetchTenantCommissionStatements(selectedTenantId, 0, 20),
    ]);
    if (bRes.ok) setSummary(bRes.data);
    else setError(bRes.error);
    if (pRes.ok) setPolicies(pRes.data);
    if (sRes.ok) setSnapshots(sRes.data.content);
    setLoading(false);
  }, [selectedTenantId]);

  useEffect(() => {
    loadData();
  }, [loadData]);

  const handleGenerateStatement = async (snapshotId: string) => {
    setError(null);
    setNotice(null);
    const res = await generateCommissionStatementDoc(selectedTenantId, snapshotId);
    if (res.ok) {
      setNotice(`Generated statement ${res.data.documentNumber}`);
      if (res.data.documentStatus === 'GENERATED') {
        await downloadFinancialDocumentPdf(res.data.id, res.data.documentNumber);
      }
    } else {
      setError(res.error);
    }
  };

  return (
    <div className="flex min-h-screen flex-col bg-gray-50">
      <Header />
      <main className="flex-1 py-8">
        <div className="max-w-7xl mx-auto px-4 sm:px-6 lg:px-8">
          <div className="flex items-center justify-between flex-wrap gap-4 mb-5">
            <div>
              <h1 className="text-2xl font-extrabold text-gray-900">Owner Financial Summary</h1>
              <p className="text-sm text-gray-500">
                Platform-collected funds, owner-held offline collections, commission snapshots & payable balances
              </p>
            </div>
            {tenantOptions.length > 0 && (
              <select
                value={selectedTenantId}
                onChange={(e) => setSelectedTenantId(e.target.value)}
                data-testid="finance-tenant-select"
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
          {notice && <div className="mb-4 rounded-xl border border-emerald-200 bg-emerald-50 p-3 text-xs text-emerald-800">{notice}</div>}

          {loading ? (
            <div className="h-48 rounded-xl bg-gray-200 animate-pulse" />
          ) : summary ? (
            <div className="space-y-6">
              <div className="grid grid-cols-1 sm:grid-cols-2 lg:grid-cols-4 gap-4" data-testid="owner-balance-cards">
                <div className="rounded-xl border border-gray-200 bg-white p-4 shadow-sm">
                  <p className="text-xs text-gray-500 font-medium">Platform-Collected Online Gross</p>
                  <p className="mt-1 text-xl font-extrabold text-gray-900">{formatPaise(summary.platformCollectedGrossPaise)}</p>
                </div>
                <div className="rounded-xl border border-gray-200 bg-white p-4 shadow-sm">
                  <p className="text-xs text-gray-500 font-medium">Owner-Held Offline Net (Cash/UPI)</p>
                  <p className="mt-1 text-xl font-extrabold text-blue-700">{formatPaise(summary.ownerHeldOfflineNetPaise)}</p>
                </div>
                <div className="rounded-xl border border-emerald-200 bg-emerald-50 p-4 shadow-sm">
                  <p className="text-xs text-emerald-800 font-medium">Owner Payable Balance</p>
                  <p className="mt-1 text-xl font-extrabold text-emerald-900">{formatPaise(summary.ownerPayableBalancePaise)}</p>
                  <p className="text-[11px] text-emerald-700 mt-1">
                    Eligible for Batch: {formatPaise(summary.eligibleSettlementPaise)}
                  </p>
                </div>
                <div className="rounded-xl border border-indigo-200 bg-indigo-50 p-4 shadow-sm">
                  <p className="text-xs text-indigo-800 font-medium">Net Platform Commission</p>
                  <p className="mt-1 text-xl font-extrabold text-indigo-900">{formatPaise(summary.netCommissionPaise)}</p>
                  <p className="text-[11px] text-indigo-700 mt-1">
                    Recognized {formatPaise(summary.commissionRecognizedPaise)} − Reversed {formatPaise(summary.commissionReversedPaise)}
                  </p>
                </div>
              </div>

              {(summary.unallocatedCustomerFundsPaise > 0 || summary.ownerCommissionReceivableBalancePaise > 0 || summary.unresolvedPostingCount > 0) && (
                <div className="grid grid-cols-1 sm:grid-cols-3 gap-4">
                  <div className="rounded-xl border border-amber-200 bg-amber-50 p-4 text-xs">
                    <div className="font-semibold text-amber-900">Unallocated Customer Funds (Late/Conflict)</div>
                    <div className="mt-1 text-lg font-bold text-amber-900">{formatPaise(summary.unallocatedCustomerFundsPaise)}</div>
                  </div>
                  <div className="rounded-xl border border-purple-200 bg-purple-50 p-4 text-xs">
                    <div className="font-semibold text-purple-900">Owner Commission Receivable (Offline)</div>
                    <div className="mt-1 text-lg font-bold text-purple-900">{formatPaise(summary.ownerCommissionReceivableBalancePaise)}</div>
                  </div>
                  <div className="rounded-xl border border-red-200 bg-red-50 p-4 text-xs">
                    <div className="font-semibold text-red-900">Unresolved Posting Events</div>
                    <div className="mt-1 text-lg font-bold text-red-900">{summary.unresolvedPostingCount}</div>
                  </div>
                </div>
              )}

              {/* Active Commission Policies */}
              <div className="rounded-xl border border-gray-200 bg-white p-5 shadow-sm">
                <h2 className="text-sm font-bold text-gray-900 mb-3">Commission Policy Rules</h2>
                <div className="overflow-x-auto">
                  <table className="min-w-full text-xs">
                    <thead className="bg-gray-50 text-gray-600">
                      <tr>
                        <th className="px-3 py-2 text-left">Policy</th>
                        <th className="px-3 py-2 text-left">Rate</th>
                        <th className="px-3 py-2 text-left">Sources</th>
                        <th className="px-3 py-2 text-left">Refund Reversal</th>
                        <th className="px-3 py-2 text-left">Scope</th>
                      </tr>
                    </thead>
                    <tbody className="divide-y divide-gray-100">
                      {policies.map((p) => (
                        <tr key={p.id}>
                          <td className="px-3 py-2 font-mono font-semibold">{p.policyCode} v{p.policyVersion}</td>
                          <td className="px-3 py-2">{(p.rateBasisPoints / 100).toFixed(2)}% ({p.rateBasisPoints} bps)</td>
                          <td className="px-3 py-2">{p.applicablePaymentSources}</td>
                          <td className="px-3 py-2">{p.refundReversalPolicy}</td>
                          <td className="px-3 py-2">{p.testFixture ? 'Test/Dev Fixture' : 'Commercial'}</td>
                        </tr>
                      ))}
                    </tbody>
                  </table>
                </div>
              </div>

              {/* Commission Snapshots */}
              <div className="rounded-xl border border-gray-200 bg-white p-5 shadow-sm">
                <h2 className="text-sm font-bold text-gray-900 mb-3">Commission Snapshots</h2>
                {snapshots.length === 0 ? (
                  <p className="text-xs text-gray-500">No commission snapshots recorded yet.</p>
                ) : (
                  <div className="overflow-x-auto">
                    <table className="min-w-full text-xs">
                      <thead className="bg-gray-50 text-gray-600">
                        <tr>
                          <th className="px-3 py-2 text-left">Booking Ref</th>
                          <th className="px-3 py-2 text-left">Status</th>
                          <th className="px-3 py-2 text-right">Eligible</th>
                          <th className="px-3 py-2 text-right">Commission</th>
                          <th className="px-3 py-2 text-right">Reversed</th>
                          <th className="px-3 py-2 text-right">Statement PDF</th>
                        </tr>
                      </thead>
                      <tbody className="divide-y divide-gray-100">
                        {snapshots.map((s) => (
                          <tr key={s.id}>
                            <td className="px-3 py-2 font-mono">{s.bookingReference}</td>
                            <td className="px-3 py-2 font-semibold">{s.status}</td>
                            <td className="px-3 py-2 text-right">{formatPaise(s.eligibleAmountPaise)}</td>
                            <td className="px-3 py-2 text-right">{formatPaise(s.commissionAmountPaise)}</td>
                            <td className="px-3 py-2 text-right text-amber-700">{formatPaise(s.reversedCommissionPaise)}</td>
                            <td className="px-3 py-2 text-right">
                              <button
                                type="button"
                                onClick={() => handleGenerateStatement(s.id)}
                                className="text-brand-600 font-semibold hover:underline"
                              >
                                Statement PDF
                              </button>
                            </td>
                          </tr>
                        ))}
                      </tbody>
                    </table>
                  </div>
                )}
              </div>
            </div>
          ) : (
            <div className="rounded-xl border border-gray-200 bg-white p-6 text-sm text-gray-600">
              No venue tenant assigned to this account.
            </div>
          )}
        </div>
      </main>
      <Footer />
    </div>
  );
}

export default function OwnerFinanceSummaryPage() {
  return (
    <ProtectedRoute allowedRoles={['VENUE_OWNER', 'FINANCE_MANAGER', 'PLATFORM_ADMIN']}>
      <OwnerFinanceSummaryContent />
    </ProtectedRoute>
  );
}
