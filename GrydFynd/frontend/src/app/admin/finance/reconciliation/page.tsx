'use client';

import React, { useEffect, useState, useCallback } from 'react';
import { ProtectedRoute } from '@/components/auth/ProtectedRoute';
import Header from '@/components/ui/Header';
import Footer from '@/components/ui/Footer';
import { FinanceSubNav } from '@/components/finance/FinanceSubNav';
import {
  acknowledgeReconciliationCase,
  fetchReconciliationCases,
  fetchReconciliationMetrics,
  resolveReconciliationCase,
  retryReconciliationCaseWork,
  runReconciliationWorker,
} from '@/lib/api/refunds';
import type { ReconciliationCaseItem, ReconciliationMetricsResponse } from '@/types/payment';

function FinanceReconciliationContent() {
  const [metrics, setMetrics] = useState<ReconciliationMetricsResponse | null>(null);
  const [cases, setCases] = useState<ReconciliationCaseItem[]>([]);
  const [statusFilter, setStatusFilter] = useState<string>('');
  const [loading, setLoading] = useState(true);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [notice, setNotice] = useState<string | null>(null);

  const [resolvingCase, setResolvingCase] = useState<ReconciliationCaseItem | null>(null);
  const [resolutionNotes, setResolutionNotes] = useState('');

  const loadAll = useCallback(async () => {
    setLoading(true);
    setError(null);
    const [mRes, cRes] = await Promise.all([
      fetchReconciliationMetrics(),
      fetchReconciliationCases({ status: statusFilter || undefined, page: 0, size: 50 }),
    ]);
    if (mRes.ok && mRes.data) setMetrics(mRes.data);
    else if (!mRes.ok) setError(mRes.error ?? 'Failed to load reconciliation metrics.');

    if (cRes.ok && cRes.data) setCases(cRes.data.content);
    else if (!cRes.ok) setError(cRes.error ?? 'Failed to load reconciliation cases.');
    setLoading(false);
  }, [statusFilter]);

  useEffect(() => {
    loadAll();
  }, [loadAll]);

  const handleRunWorker = async () => {
    setBusy(true);
    setError(null);
    const res = await runReconciliationWorker();
    setBusy(false);
    if (res.ok && res.data) {
      setNotice(`Reconciliation worker completed batch (${res.data.processedWorkCount} items processed).`);
      await loadAll();
    } else if (!res.ok) {
      setError(res.error ?? 'Failed to run reconciliation worker.');
    }
  };

  const handleAcknowledge = async (caseId: string) => {
    setBusy(true);
    const res = await acknowledgeReconciliationCase(caseId);
    setBusy(false);
    if (res.ok) await loadAll();
    else setError(res.error ?? 'Failed to acknowledge case.');
  };

  const handleRetryWork = async (caseId: string) => {
    setBusy(true);
    const res = await retryReconciliationCaseWork(caseId);
    setBusy(false);
    if (res.ok) {
      setNotice('Re-queued work item for immediate reconciliation worker retry.');
      await loadAll();
    } else setError(res.error ?? 'Failed to re-queue work.');
  };

  const handleResolveSubmit = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!resolvingCase || !resolutionNotes.trim()) return;
    setBusy(true);
    setError(null);
    const res = await resolveReconciliationCase(resolvingCase.caseId, {
      resolutionNotes: resolutionNotes.trim(),
    });
    setBusy(false);
    if (res.ok) {
      setNotice(`Case ${resolvingCase.caseNumber} marked RESOLVED.`);
      setResolvingCase(null);
      setResolutionNotes('');
      await loadAll();
    } else if (!res.ok) {
      setError(res.error ?? 'Failed to resolve case.');
    }
  };

  return (
    <div className="min-h-screen flex flex-col bg-gray-50">
      <Header />
      <main className="flex-grow max-w-6xl w-full mx-auto px-4 py-8 space-y-6">
        <FinanceSubNav />
        <div className="flex flex-col md:flex-row md:items-center md:justify-between border-b border-gray-200 pb-5 gap-4">
          <div>
            <span className="px-2.5 py-0.5 rounded-full text-xs font-semibold bg-indigo-100 text-indigo-800">
              Financial Recovery & Reconciliation
            </span>
            <h1 className="text-2xl font-bold text-gray-900 mt-1">
              Payment & Refund Reconciliation Console
            </h1>
            <p className="text-xs text-gray-500">
              Monitor lease worker queues, compensation recovery backlogs, ambiguous gateway states, and manual-review cases.
            </p>
          </div>
          <div className="flex items-center gap-3">
            <button
              type="button"
              data-testid="run-reconciliation-worker-btn"
              onClick={handleRunWorker}
              disabled={busy}
              className="rounded-lg bg-indigo-600 px-4 py-2 text-xs font-semibold text-white hover:bg-indigo-700 disabled:opacity-50"
            >
              {busy ? 'Running...' : 'Run Reconciliation Worker Now'}
            </button>
            <button
              type="button"
              onClick={loadAll}
              className="rounded-lg border border-gray-300 bg-white px-3.5 py-2 text-xs font-semibold text-gray-700 hover:bg-gray-50"
            >
              Refresh
            </button>
          </div>
        </div>

        {error && (
          <div className="rounded-lg border border-red-200 bg-red-50 p-3 text-xs text-red-800">{error}</div>
        )}
        {notice && (
          <div className="rounded-lg border border-emerald-200 bg-emerald-50 p-3 text-xs text-emerald-800">{notice}</div>
        )}

        {/* Metrics Grid */}
        {metrics && (
          <div className="grid grid-cols-2 sm:grid-cols-4 gap-4 text-xs">
            <div className="rounded-xl border border-gray-200 bg-white p-4">
              <p className="text-gray-500">Pending / Processing Refunds</p>
              <p className="text-2xl font-extrabold text-gray-900 mt-1">
                {metrics.pendingOrProcessingRefundCount}
              </p>
            </div>
            <div className="rounded-xl border border-orange-200 bg-orange-50/50 p-4">
              <p className="text-orange-700 font-medium">Reconciliation Required</p>
              <p className="text-2xl font-extrabold text-orange-900 mt-1">
                {metrics.reconciliationRequiredRefundCount}
              </p>
            </div>
            <div className="rounded-xl border border-amber-200 bg-amber-50/50 p-4">
              <p className="text-amber-700 font-medium">Unresolved Compensations</p>
              <p className="text-2xl font-extrabold text-amber-900 mt-1">
                {metrics.unresolvedCompensationCount}
              </p>
            </div>
            <div className="rounded-xl border border-red-200 bg-red-50/50 p-4">
              <p className="text-red-700 font-medium">Open Manual Cases</p>
              <p className="text-2xl font-extrabold text-red-900 mt-1">
                {metrics.openCaseCount}
              </p>
              <p className="text-[10px] text-red-700 mt-0.5">
                Oldest age: {metrics.oldestUnresolvedCaseAgeSeconds}s · Failed refunds: {metrics.failedRefundCount}
              </p>
            </div>
          </div>
        )}

        {/* Filter */}
        <div className="bg-white rounded-xl border border-gray-200 p-4 flex items-center gap-3 text-xs">
          <label className="font-semibold text-gray-700">Case Status:</label>
          <select
            value={statusFilter}
            onChange={(e) => setStatusFilter(e.target.value)}
            className="rounded-lg border border-gray-300 px-3 py-1.5 bg-white"
          >
            <option value="">All Statuses</option>
            <option value="OPEN">OPEN</option>
            <option value="IN_REVIEW">IN_REVIEW</option>
            <option value="RECONCILIATION_REQUESTED">RECONCILIATION_REQUESTED</option>
            <option value="RESOLVED">RESOLVED</option>
            <option value="DISMISSED">DISMISSED</option>
          </select>
        </div>

        {/* Cases Table */}
        <div className="bg-white rounded-xl border border-gray-200 shadow-sm overflow-x-auto">
          {loading ? (
            <div className="p-10 text-center text-xs text-gray-400">Loading reconciliation cases...</div>
          ) : cases.length === 0 ? (
            <div className="p-10 text-center text-xs text-gray-500">No reconciliation cases found.</div>
          ) : (
            <table className="w-full text-left text-xs">
              <thead className="bg-gray-50 border-b border-gray-200 text-[11px] font-semibold uppercase text-gray-500">
                <tr>
                  <th className="py-3 px-4">Case</th>
                  <th className="py-3 px-4">Tenant / Booking</th>
                  <th className="py-3 px-4">Type & Reason</th>
                  <th className="py-3 px-4">Attempts</th>
                  <th className="py-3 px-4">Status</th>
                  <th className="py-3 px-4 text-right">Actions</th>
                </tr>
              </thead>
              <tbody className="divide-y divide-gray-100">
                {cases.map((c) => (
                  <tr key={c.caseId} className="hover:bg-gray-50">
                    <td className="py-3 px-4 font-mono font-bold text-gray-900">
                      {c.caseNumber}
                      {c.refundReference && (
                        <div className="text-[10px] font-normal text-brand-700">{c.refundReference}</div>
                      )}
                    </td>
                    <td className="py-3 px-4">
                      <div className="font-semibold text-gray-900">{c.tenantName || c.tenantId}</div>
                      <div className="text-[11px] text-gray-500">{c.bookingReference || '-'}</div>
                    </td>
                    <td className="py-3 px-4 max-w-xs">
                      <div className="font-semibold text-gray-800">{c.caseType}</div>
                      <div className="text-[11px] text-gray-600 truncate">
                        {c.sanitizedFailureReason || '-'}
                      </div>
                    </td>
                    <td className="py-3 px-4">{c.attemptCount}</td>
                    <td className="py-3 px-4">
                      <span className="inline-block rounded-full bg-gray-100 px-2.5 py-0.5 text-[10px] font-bold uppercase text-gray-800">
                        {c.status}
                      </span>
                    </td>
                    <td className="py-3 px-4 text-right space-x-1.5">
                      {c.status === 'OPEN' && (
                        <button
                          type="button"
                          onClick={() => handleAcknowledge(c.caseId)}
                          className="rounded border border-gray-300 px-2 py-1 text-[11px] font-semibold text-gray-700 hover:bg-gray-100"
                        >
                          Acknowledge
                        </button>
                      )}
                      {c.reconciliationWorkId && c.status !== 'RESOLVED' && (
                        <button
                          type="button"
                          onClick={() => handleRetryWork(c.caseId)}
                          className="rounded bg-blue-600 px-2 py-1 text-[11px] font-semibold text-white hover:bg-blue-700"
                        >
                          Retry Work
                        </button>
                      )}
                      {c.status !== 'RESOLVED' && c.status !== 'DISMISSED' && (
                        <button
                          type="button"
                          onClick={() => {
                            setResolvingCase(c);
                            setResolutionNotes('');
                          }}
                          className="rounded bg-emerald-600 px-2 py-1 text-[11px] font-semibold text-white hover:bg-emerald-700"
                        >
                          Resolve
                        </button>
                      )}
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          )}
        </div>
      </main>
      <Footer />

      {resolvingCase && (
        <div className="fixed inset-0 z-50 flex items-center justify-center bg-black/50 p-4">
          <form
            onSubmit={handleResolveSubmit}
            className="w-full max-w-md rounded-2xl bg-white p-6 shadow-xl space-y-3 text-xs"
          >
            <h3 className="text-base font-bold text-gray-900">
              Resolve Case {resolvingCase.caseNumber}
            </h3>
            <p className="text-gray-600">
              Provide verified settlement/reconciliation notes. Unsettled gateway refunds cannot be arbitrarily closed.
            </p>
            <textarea
              required
              rows={3}
              value={resolutionNotes}
              onChange={(e) => setResolutionNotes(e.target.value)}
              placeholder="Verified against gateway dashboard / payout confirmed..."
              className="w-full rounded-lg border border-gray-300 px-3 py-2 resize-none"
            />
            <div className="flex gap-2 pt-2">
              <button
                type="button"
                onClick={() => setResolvingCase(null)}
                className="flex-1 rounded-lg border border-gray-300 py-2 font-semibold text-gray-700"
              >
                Cancel
              </button>
              <button
                type="submit"
                disabled={busy}
                className="flex-1 rounded-lg bg-emerald-600 py-2 font-semibold text-white hover:bg-emerald-700"
              >
                Confirm Resolution
              </button>
            </div>
          </form>
        </div>
      )}
    </div>
  );
}

export default function FinanceReconciliationPage() {
  return (
    <ProtectedRoute allowedRoles={['FINANCE_MANAGER', 'VENUE_OWNER', 'PLATFORM_ADMIN']}>
      <FinanceReconciliationContent />
    </ProtectedRoute>
  );
}
