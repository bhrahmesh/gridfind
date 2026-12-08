'use client';

import React, { useCallback, useEffect, useState } from 'react';
import { ProtectedRoute } from '@/components/auth/ProtectedRoute';
import Header from '@/components/ui/Header';
import Footer from '@/components/ui/Footer';
import { FinanceSubNav } from '@/components/finance/FinanceSubNav';
import { fetchAccountingIntegrityReport, fetchTrialBalance } from '@/lib/api/financial';
import type { AccountingIntegrityReport, TrialBalanceReport } from '@/types/financial';
import { formatPaise } from '@/lib/calendar/timezone';

function TrialBalanceContent() {
  const [tb, setTb] = useState<TrialBalanceReport | null>(null);
  const [integrity, setIntegrity] = useState<AccountingIntegrityReport | null>(null);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);

  const loadAll = useCallback(async () => {
    setLoading(true);
    setError(null);
    const [tbRes, intRes] = await Promise.all([
      fetchTrialBalance({ currency: 'INR' }),
      fetchAccountingIntegrityReport({ currency: 'INR' }),
    ]);
    if (tbRes.ok) setTb(tbRes.data);
    else setError(tbRes.error);
    if (intRes.ok) setIntegrity(intRes.data);
    setLoading(false);
  }, []);

  useEffect(() => {
    loadAll();
  }, [loadAll]);

  return (
    <div className="flex min-h-screen flex-col bg-gray-50">
      <Header />
      <main className="flex-1 py-8">
        <div className="max-w-7xl mx-auto px-4 sm:px-6 lg:px-8">
          <div className="flex items-center justify-between flex-wrap gap-4 mb-5">
            <div>
              <h1 className="text-2xl font-extrabold text-gray-900">Trial Balance & Accounting Integrity</h1>
              <p className="text-sm text-gray-500">
                Real-time double-entry balance proof and accounting reconciliation invariants
              </p>
            </div>
            <button
              type="button"
              onClick={loadAll}
              className="rounded-lg bg-brand-600 px-3 py-2 text-xs font-semibold text-white hover:bg-brand-700"
            >
              Refresh Verification
            </button>
          </div>

          <FinanceSubNav />

          {error && <div className="mb-4 rounded-xl border border-red-200 bg-red-50 p-3 text-xs text-red-700">{error}</div>}

          {loading ? (
            <div className="h-48 rounded-xl bg-gray-200 animate-pulse" />
          ) : (
            <div className="space-y-6">
              {tb && (
                <div
                  data-testid="trial-balance-summary"
                  className={`rounded-xl border p-4 flex flex-wrap items-center justify-between gap-4 ${
                    tb.balanced ? 'border-emerald-200 bg-emerald-50' : 'border-red-300 bg-red-50'
                  }`}
                >
                  <div>
                    <p className="text-sm font-bold text-gray-900">
                      Book {tb.accountingBookCode} — {tb.balanced ? 'BALANCED ✓' : 'UNBALANCED ✕'}
                    </p>
                    <p className="text-xs text-gray-700 mt-1">
                      Closing Debits: <strong>{formatPaise(tb.totalClosingDebitsPaise)}</strong> | Closing Credits:{' '}
                      <strong>{formatPaise(tb.totalClosingCreditsPaise)}</strong> | Closing Difference:{' '}
                      <strong data-testid="closing-difference">{tb.closingDifferencePaise} paise</strong>
                    </p>
                  </div>
                  {integrity && (
                    <div className="text-xs space-y-0.5 text-right">
                      <div className="font-bold">
                        Integrity Check: {integrity.clean ? 'CLEAN ✓' : 'ATTENTION REQUIRED'}
                      </div>
                      <div className="text-gray-600">
                        Unbalanced Txs: {integrity.unbalancedTransactionCount} • Failed Postings: {integrity.failedPostingEventCount} • Unposted Payments: {integrity.unpostedRecordedPaymentCount}
                      </div>
                    </div>
                  )}
                </div>
              )}

              {tb && (
                <div className="rounded-xl border border-gray-200 bg-white p-5 shadow-sm">
                  <h2 className="text-sm font-bold text-gray-900 mb-3">Account Balances ({tb.accounts.length})</h2>
                  <div className="overflow-x-auto">
                    <table className="min-w-full text-xs">
                      <thead className="bg-gray-50 text-gray-600">
                        <tr>
                          <th className="px-3 py-2 text-left">Account Code</th>
                          <th className="px-3 py-2 text-left">Account Name</th>
                          <th className="px-3 py-2 text-left">Type</th>
                          <th className="px-3 py-2 text-right">Closing Debits</th>
                          <th className="px-3 py-2 text-right">Closing Credits</th>
                          <th className="px-3 py-2 text-right">Net Balance (Normal)</th>
                        </tr>
                      </thead>
                      <tbody className="divide-y divide-gray-100">
                        {tb.accounts.map((a) => (
                          <tr key={a.accountId}>
                            <td className="px-3 py-2 font-mono font-semibold">{a.accountCode}</td>
                            <td className="px-3 py-2">{a.accountName}</td>
                            <td className="px-3 py-2">{a.accountType} ({a.normalBalance})</td>
                            <td className="px-3 py-2 text-right">{formatPaise(a.closingDebitPaise)}</td>
                            <td className="px-3 py-2 text-right">{formatPaise(a.closingCreditPaise)}</td>
                            <td className="px-3 py-2 text-right font-bold">{formatPaise(a.closingNetBalancePaise)}</td>
                          </tr>
                        ))}
                      </tbody>
                      <tfoot className="bg-gray-100 font-bold">
                        <tr>
                          <td colSpan={3} className="px-3 py-2 text-right">Totals</td>
                          <td className="px-3 py-2 text-right">{formatPaise(tb.totalClosingDebitsPaise)}</td>
                          <td className="px-3 py-2 text-right">{formatPaise(tb.totalClosingCreditsPaise)}</td>
                          <td className="px-3 py-2 text-right">Diff: {formatPaise(tb.closingDifferencePaise)}</td>
                        </tr>
                      </tfoot>
                    </table>
                  </div>
                </div>
              )}
            </div>
          )}
        </div>
      </main>
      <Footer />
    </div>
  );
}

export default function TrialBalancePage() {
  return (
    <ProtectedRoute allowedRoles={['VENUE_OWNER', 'FINANCE_MANAGER', 'PLATFORM_ADMIN']}>
      <TrialBalanceContent />
    </ProtectedRoute>
  );
}
