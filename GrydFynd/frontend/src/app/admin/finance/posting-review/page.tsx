'use client';

import React, { useCallback, useEffect, useState } from 'react';
import { ProtectedRoute } from '@/components/auth/ProtectedRoute';
import { useAuth } from '@/hooks/useAuth';
import Header from '@/components/ui/Header';
import Footer from '@/components/ui/Footer';
import { FinanceSubNav } from '@/components/finance/FinanceSubNav';
import {
  fetchPostingEvents,
  retryPostingEvent,
  runDocumentJobsWorker,
  runHistoricalBackfill,
  runPostingWorker,
} from '@/lib/api/financial';
import type { BackfillReport, FinancialPostingEventDto } from '@/types/financial';

function PostingReviewContent() {
  const { user } = useAuth();
  const isPlatformAdmin = user?.globalRoles?.includes('PLATFORM_ADMIN');

  const [events, setEvents] = useState<FinancialPostingEventDto[]>([]);
  const [statusFilter, setStatusFilter] = useState('');
  const [backfillReport, setBackfillReport] = useState<BackfillReport | null>(null);
  const [loading, setLoading] = useState(true);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [notice, setNotice] = useState<string | null>(null);

  const loadEvents = useCallback(async () => {
    setLoading(true);
    setError(null);
    const res = await fetchPostingEvents({ status: statusFilter || undefined, size: 50 });
    if (res.ok) setEvents(res.data.content);
    else setError(res.error);
    setLoading(false);
  }, [statusFilter]);

  useEffect(() => {
    loadEvents();
  }, [loadEvents]);

  return (
    <div className="flex min-h-screen flex-col bg-gray-50">
      <Header />
      <main className="flex-1 py-8">
        <div className="max-w-7xl mx-auto px-4 sm:px-6 lg:px-8">
          <div className="flex items-center justify-between flex-wrap gap-4 mb-5">
            <div>
              <h1 className="text-2xl font-extrabold text-gray-900">Financial Posting Queue & Historical Backfill</h1>
              <p className="text-sm text-gray-500">
                Inspect durable ledger posting events, recover PDF/posting workers, and run safe idempotent backfill
              </p>
            </div>
            <div className="flex items-center gap-2 flex-wrap">
              <button
                type="button"
                disabled={busy}
                onClick={async () => {
                  setBusy(true);
                  const r = await runPostingWorker();
                  setBusy(false);
                  if (r.ok) {
                    setNotice(`Posting worker processed ${r.data.processedCount} event(s).`);
                    await loadEvents();
                  } else setError(r.error);
                }}
                className="rounded-lg bg-brand-600 px-3 py-1.5 text-xs font-semibold text-white hover:bg-brand-700 disabled:opacity-50"
              >
                Run Posting Worker
              </button>
              <button
                type="button"
                disabled={busy}
                onClick={async () => {
                  setBusy(true);
                  const r = await runDocumentJobsWorker();
                  setBusy(false);
                  if (r.ok) setNotice(`Document worker processed ${r.data.processedCount} job(s).`);
                  else setError(r.error);
                }}
                className="rounded-lg bg-indigo-600 px-3 py-1.5 text-xs font-semibold text-white hover:bg-indigo-700 disabled:opacity-50"
              >
                Run Document Worker
              </button>
              {isPlatformAdmin && (
                <>
                  <button
                    type="button"
                    disabled={busy}
                    onClick={async () => {
                      setBusy(true);
                      const r = await runHistoricalBackfill({ dryRun: true });
                      setBusy(false);
                      if (r.ok) setBackfillReport(r.data);
                      else setError(r.error);
                    }}
                    className="rounded-lg border border-gray-300 bg-white px-3 py-1.5 text-xs font-semibold text-gray-700 hover:bg-gray-50"
                  >
                    Backfill Dry Run
                  </button>
                  <button
                    type="button"
                    disabled={busy}
                    onClick={async () => {
                      setBusy(true);
                      const r = await runHistoricalBackfill({ dryRun: false });
                      setBusy(false);
                      if (r.ok) {
                        setBackfillReport(r.data);
                        await loadEvents();
                      } else setError(r.error);
                    }}
                    className="rounded-lg bg-amber-600 px-3 py-1.5 text-xs font-semibold text-white hover:bg-amber-700 disabled:opacity-50"
                  >
                    Execute Backfill
                  </button>
                </>
              )}
            </div>
          </div>

          <FinanceSubNav />

          {error && <div className="mb-4 rounded-xl border border-red-200 bg-red-50 p-3 text-xs text-red-700">{error}</div>}
          {notice && <div className="mb-4 rounded-xl border border-emerald-200 bg-emerald-50 p-3 text-xs text-emerald-800">{notice}</div>}

          {backfillReport && (
            <div className="mb-5 rounded-xl border border-indigo-200 bg-indigo-50 p-4 text-xs text-indigo-900">
              <strong>{backfillReport.dryRun ? 'Backfill Dry-Run Report' : 'Backfill Execution Report'}:</strong>{' '}
              Payments Inventoried={backfillReport.inventoriedPayments} (Online={backfillReport.onlinePaymentsMatched}, Late={backfillReport.latePaymentsMatched}, Offline={backfillReport.offlinePaymentsMatched}) | Refunds={backfillReport.processedRefundsMatched} | Unclassified Commission={backfillReport.unclassifiedHistoricalCommissionCount} | Newly Posted={backfillReport.newlyPostedTransactions} | Trial Balance Balanced={backfillReport.trialBalanceBalancedAfterRun ? 'YES' : 'NO'}
            </div>
          )}

          <div className="rounded-xl border border-gray-200 bg-white p-5 shadow-sm">
            <div className="flex items-center justify-between mb-3">
              <h2 className="text-sm font-bold text-gray-900">Posting Events ({events.length})</h2>
              <select
                value={statusFilter}
                onChange={(e) => setStatusFilter(e.target.value)}
                className="rounded-lg border border-gray-300 bg-white px-2.5 py-1 text-xs"
              >
                <option value="">All Statuses</option>
                <option value="PENDING">PENDING</option>
                <option value="POSTED">POSTED</option>
                <option value="NOOP">NOOP</option>
                <option value="FAILED">FAILED</option>
                <option value="MANUAL_REVIEW">MANUAL_REVIEW</option>
              </select>
            </div>

            {loading ? (
              <div className="h-40 rounded-lg bg-gray-100 animate-pulse" />
            ) : (
              <div className="overflow-x-auto">
                <table className="min-w-full text-xs">
                  <thead className="bg-gray-50 text-gray-600">
                    <tr>
                      <th className="px-3 py-2 text-left">Event Type</th>
                      <th className="px-3 py-2 text-left">Status</th>
                      <th className="px-3 py-2 text-left">Attempts</th>
                      <th className="px-3 py-2 text-left">Ledger Tx</th>
                      <th className="px-3 py-2 text-left">Last Error</th>
                      <th className="px-3 py-2 text-right">Action</th>
                    </tr>
                  </thead>
                  <tbody className="divide-y divide-gray-100">
                    {events.map((ev) => (
                      <tr key={ev.id}>
                        <td className="px-3 py-2 font-mono">{ev.eventType}</td>
                        <td className="px-3 py-2 font-semibold">{ev.status}</td>
                        <td className="px-3 py-2">{ev.attemptCount}/{ev.maxAttempts}</td>
                        <td className="px-3 py-2 font-mono">{ev.ledgerTransactionId ? ev.ledgerTransactionId.slice(0, 8) : '—'}</td>
                        <td className="px-3 py-2 text-red-700">{ev.lastErrorMessage || '—'}</td>
                        <td className="px-3 py-2 text-right">
                          {(ev.status === 'FAILED' || ev.status === 'MANUAL_REVIEW') && (
                            <button
                              type="button"
                              onClick={async () => {
                                const r = await retryPostingEvent(ev.id);
                                if (r.ok) await loadEvents();
                                else setError(r.error);
                              }}
                              className="text-amber-700 font-semibold hover:underline"
                            >
                              Retry Posting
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

export default function PostingReviewPage() {
  return (
    <ProtectedRoute allowedRoles={['VENUE_OWNER', 'FINANCE_MANAGER', 'PLATFORM_ADMIN']}>
      <PostingReviewContent />
    </ProtectedRoute>
  );
}
