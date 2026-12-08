'use client';

import React, { useCallback, useEffect, useMemo, useState } from 'react';
import { ProtectedRoute } from '@/components/auth/ProtectedRoute';
import { useAuth } from '@/hooks/useAuth';
import Header from '@/components/ui/Header';
import Footer from '@/components/ui/Footer';
import { FinanceSubNav } from '@/components/finance/FinanceSubNav';
import {
  approveSettlementBatch,
  cancelSettlementBatch,
  downloadFinancialDocumentPdf,
  fetchLedgerAccounts,
  fetchTenantSettlementAccruals,
  fetchTenantSettlementBatches,
  generateSettlementStatementDoc,
  markSettlementAccrualEligible,
  prepareSettlementBatch,
  submitSettlementBatchForReview,
} from '@/lib/api/financial';
import type { SettlementAccrualDto, SettlementBatchDto } from '@/types/financial';
import type { TenantMembership } from '@/types/auth';
import { formatPaise } from '@/lib/calendar/timezone';

function SettlementsContent() {
  const { user } = useAuth();
  const memberships: TenantMembership[] = useMemo(
    () => (user?.memberships || []).filter((m) => ['VENUE_OWNER', 'FINANCE_MANAGER'].includes(m.role)),
    [user?.memberships]
  );
  const canManageBatches =
    user?.globalRoles?.includes('PLATFORM_ADMIN') ||
    user?.globalRoles?.includes('FINANCE_MANAGER') ||
    user?.memberships?.some((m: TenantMembership) => m.role === 'FINANCE_MANAGER');

  const [tenantOptions, setTenantOptions] = useState<{ tenantId: string; tenantName: string }[]>([]);
  const [selectedTenantId, setSelectedTenantId] = useState('');
  const [accruals, setAccruals] = useState<SettlementAccrualDto[]>([]);
  const [batches, setBatches] = useState<SettlementBatchDto[]>([]);
  const [selectedAccrualIds, setSelectedAccrualIds] = useState<string[]>([]);
  const [batchNotes, setBatchNotes] = useState('');
  const [loading, setLoading] = useState(true);
  const [busy, setBusy] = useState(false);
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

  const loadAll = useCallback(async () => {
    if (!selectedTenantId) return;
    setLoading(true);
    setError(null);
    const [aRes, bRes] = await Promise.all([
      fetchTenantSettlementAccruals(selectedTenantId, { size: 50 }),
      fetchTenantSettlementBatches(selectedTenantId, 0, 25),
    ]);
    if (aRes.ok) setAccruals(aRes.data.content);
    else setError(aRes.error);
    if (bRes.ok) setBatches(bRes.data.content);
    setLoading(false);
  }, [selectedTenantId]);

  useEffect(() => {
    loadAll();
  }, [loadAll]);

  const handlePrepareBatch = async () => {
    setBusy(true);
    setError(null);
    setNotice(null);
    const res = await prepareSettlementBatch({
      tenantId: selectedTenantId,
      currency: 'INR',
      accrualIds: selectedAccrualIds.length > 0 ? selectedAccrualIds : undefined,
      notes: batchNotes || undefined,
    });
    setBusy(false);
    if (res.ok) {
      setSelectedAccrualIds([]);
      setBatchNotes('');
      setNotice(`Prepared DRAFT batch ${res.data.batchNumber}`);
      await loadAll();
    } else {
      setError(res.error);
    }
  };

  const handleStatement = async (batchId: string) => {
    setBusy(true);
    const res = await generateSettlementStatementDoc(selectedTenantId, batchId);
    setBusy(false);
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
              <h1 className="text-2xl font-extrabold text-gray-900">Settlement Accruals & Batches</h1>
              <p className="text-sm text-gray-500">
                Owner net settlement accruals (payout transfers disabled — preparation & approval only)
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
          {notice && <div className="mb-4 rounded-xl border border-emerald-200 bg-emerald-50 p-3 text-xs text-emerald-800">{notice}</div>}

          {loading ? (
            <div className="h-48 rounded-xl bg-gray-200 animate-pulse" />
          ) : (
            <div className="space-y-6">
              {canManageBatches && (
                <div className="rounded-xl border border-indigo-200 bg-indigo-50/70 p-4 flex flex-wrap items-center justify-between gap-3">
                  <div className="text-xs text-indigo-900">
                    <strong>Finance Batch Preparation:</strong> Select ELIGIBLE accruals below (or leave unselected to include all eligible) and prepare a settlement batch.
                  </div>
                  <div className="flex items-center gap-2">
                    <input
                      type="text"
                      value={batchNotes}
                      onChange={(e) => setBatchNotes(e.target.value)}
                      placeholder="Batch notes..."
                      className="rounded-lg border border-gray-300 bg-white px-3 py-1.5 text-xs"
                    />
                    <button
                      type="button"
                      disabled={busy}
                      onClick={handlePrepareBatch}
                      data-testid="prepare-batch-btn"
                      className="rounded-lg bg-indigo-600 px-3 py-1.5 text-xs font-semibold text-white hover:bg-indigo-700 disabled:opacity-50"
                    >
                      Prepare Batch
                    </button>
                  </div>
                </div>
              )}

              {/* Settlement Batches */}
              <div className="rounded-xl border border-gray-200 bg-white p-5 shadow-sm">
                <h2 className="text-sm font-bold text-gray-900 mb-3">Settlement Batches</h2>
                {batches.length === 0 ? (
                  <p className="text-xs text-gray-500">No settlement batches created yet.</p>
                ) : (
                  <div className="overflow-x-auto">
                    <table className="min-w-full text-xs">
                      <thead className="bg-gray-50 text-gray-600">
                        <tr>
                          <th className="px-3 py-2 text-left">Batch #</th>
                          <th className="px-3 py-2 text-left">Status</th>
                          <th className="px-3 py-2 text-right">Gross</th>
                          <th className="px-3 py-2 text-right">Deductions</th>
                          <th className="px-3 py-2 text-right">Net Payable</th>
                          <th className="px-3 py-2 text-right">Actions</th>
                        </tr>
                      </thead>
                      <tbody className="divide-y divide-gray-100">
                        {batches.map((b) => (
                          <tr key={b.id} data-testid={`batch-row-${b.batchNumber}`}>
                            <td className="px-3 py-2 font-mono font-semibold">{b.batchNumber}</td>
                            <td className="px-3 py-2 font-semibold">{b.status}</td>
                            <td className="px-3 py-2 text-right">{formatPaise(b.grossEligibleAmountPaise)}</td>
                            <td className="px-3 py-2 text-right">{formatPaise(b.deductionsPaise)}</td>
                            <td className="px-3 py-2 text-right font-bold">{formatPaise(b.netSettlementAmountPaise)}</td>
                            <td className="px-3 py-2 text-right space-x-2">
                              {canManageBatches && b.status === 'DRAFT' && (
                                <button
                                  type="button"
                                  disabled={busy}
                                  onClick={async () => {
                                    setBusy(true);
                                    const r = await submitSettlementBatchForReview(b.id);
                                    setBusy(false);
                                    if (r.ok) await loadAll();
                                    else setError(r.error);
                                  }}
                                  className="text-blue-600 font-semibold hover:underline"
                                >
                                  Review
                                </button>
                              )}
                              {canManageBatches && (b.status === 'DRAFT' || b.status === 'UNDER_REVIEW') && (
                                <>
                                  <button
                                    type="button"
                                    disabled={busy}
                                    onClick={async () => {
                                      setBusy(true);
                                      const r = await approveSettlementBatch(b.id, 'Approved in UI');
                                      setBusy(false);
                                      if (r.ok) await loadAll();
                                      else setError(r.error);
                                    }}
                                    data-testid={`approve-batch-${b.batchNumber}`}
                                    className="text-emerald-700 font-semibold hover:underline"
                                  >
                                    Approve
                                  </button>
                                  <button
                                    type="button"
                                    disabled={busy}
                                    onClick={async () => {
                                      setBusy(true);
                                      const r = await cancelSettlementBatch(b.id, 'Cancelled by finance');
                                      setBusy(false);
                                      if (r.ok) await loadAll();
                                      else setError(r.error);
                                    }}
                                    className="text-red-600 font-semibold hover:underline"
                                  >
                                    Cancel
                                  </button>
                                </>
                              )}
                              <button
                                type="button"
                                disabled={busy}
                                onClick={() => handleStatement(b.id)}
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

              {/* Settlement Accruals */}
              <div className="rounded-xl border border-gray-200 bg-white p-5 shadow-sm">
                <h2 className="text-sm font-bold text-gray-900 mb-3">Settlement Accruals</h2>
                {accruals.length === 0 ? (
                  <p className="text-xs text-gray-500">No settlement accruals yet.</p>
                ) : (
                  <div className="overflow-x-auto">
                    <table className="min-w-full text-xs">
                      <thead className="bg-gray-50 text-gray-600">
                        <tr>
                          {canManageBatches && <th className="px-3 py-2 text-left">Sel</th>}
                          <th className="px-3 py-2 text-left">Booking Ref</th>
                          <th className="px-3 py-2 text-left">Eligibility</th>
                          <th className="px-3 py-2 text-right">Gross</th>
                          <th className="px-3 py-2 text-right">Commission</th>
                          <th className="px-3 py-2 text-right">Refund Ded.</th>
                          <th className="px-3 py-2 text-right">Net Accrual</th>
                          {canManageBatches && <th className="px-3 py-2 text-right">Admin</th>}
                        </tr>
                      </thead>
                      <tbody className="divide-y divide-gray-100">
                        {accruals.map((a) => (
                          <tr key={a.id}>
                            {canManageBatches && (
                              <td className="px-3 py-2">
                                {a.eligibilityStatus === 'ELIGIBLE' && (
                                  <input
                                    type="checkbox"
                                    checked={selectedAccrualIds.includes(a.id)}
                                    onChange={(e) =>
                                      setSelectedAccrualIds((prev) =>
                                        e.target.checked ? [...prev, a.id] : prev.filter((id) => id !== a.id)
                                      )
                                    }
                                  />
                                )}
                              </td>
                            )}
                            <td className="px-3 py-2 font-mono">{a.bookingReference}</td>
                            <td className="px-3 py-2 font-semibold">{a.eligibilityStatus}</td>
                            <td className="px-3 py-2 text-right">{formatPaise(a.grossAmountPaise)}</td>
                            <td className="px-3 py-2 text-right">{formatPaise(a.commissionDeductedPaise)}</td>
                            <td className="px-3 py-2 text-right">{formatPaise(a.refundDeductedPaise)}</td>
                            <td className="px-3 py-2 text-right font-bold">{formatPaise(a.netAccrualPaise)}</td>
                            {canManageBatches && (
                              <td className="px-3 py-2 text-right">
                                {a.eligibilityStatus === 'PENDING_ELIGIBILITY' && (
                                  <button
                                    type="button"
                                    onClick={async () => {
                                      const r = await markSettlementAccrualEligible(a.id, 'Verified for batch');
                                      if (r.ok) await loadAll();
                                      else setError(r.error);
                                    }}
                                    className="text-indigo-600 font-semibold hover:underline"
                                  >
                                    Mark Eligible
                                  </button>
                                )}
                              </td>
                            )}
                          </tr>
                        ))}
                      </tbody>
                    </table>
                  </div>
                )}
              </div>
            </div>
          )}
        </div>
      </main>
      <Footer />
    </div>
  );
}

export default function SettlementsPage() {
  return (
    <ProtectedRoute allowedRoles={['VENUE_OWNER', 'FINANCE_MANAGER', 'PLATFORM_ADMIN']}>
      <SettlementsContent />
    </ProtectedRoute>
  );
}
