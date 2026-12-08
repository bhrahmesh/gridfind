'use client';

import React, { useCallback, useEffect, useState } from 'react';
import { ProtectedRoute } from '@/components/auth/ProtectedRoute';
import Header from '@/components/ui/Header';
import Footer from '@/components/ui/Footer';
import { FinanceSubNav } from '@/components/finance/FinanceSubNav';
import { fetchLedgerAccounts, fetchLedgerTransactions } from '@/lib/api/financial';
import type { LedgerAccountDto, LedgerTransactionDto } from '@/types/financial';
import { formatPaise } from '@/lib/calendar/timezone';

function GeneralLedgerContent() {
  const [accounts, setAccounts] = useState<LedgerAccountDto[]>([]);
  const [transactions, setTransactions] = useState<LedgerTransactionDto[]>([]);
  const [txTypeFilter, setTxTypeFilter] = useState('');
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);

  const loadAll = useCallback(async () => {
    setLoading(true);
    setError(null);
    const [aRes, tRes] = await Promise.all([
      fetchLedgerAccounts({ currency: 'INR' }),
      fetchLedgerTransactions({
        currency: 'INR',
        transactionType: txTypeFilter || undefined,
        page: 0,
        size: 30,
      }),
    ]);
    if (aRes.ok) setAccounts(aRes.data);
    else setError(aRes.error);
    if (tRes.ok) setTransactions(tRes.data.content);
    else setError(tRes.error);
    setLoading(false);
  }, [txTypeFilter]);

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
              <h1 className="text-2xl font-extrabold text-gray-900">Double-Entry General Ledger</h1>
              <p className="text-sm text-gray-500">
                Immutable posted transactions with balanced debit/credit entries and chart of accounts
              </p>
            </div>
            <select
              value={txTypeFilter}
              onChange={(e) => setTxTypeFilter(e.target.value)}
              className="rounded-lg border border-gray-300 bg-white px-3 py-2 text-xs font-medium text-gray-800"
            >
              <option value="">All Transaction Types</option>
              <option value="PAYMENT_CAPTURE">PAYMENT_CAPTURE</option>
              <option value="COMMISSION_RECOGNITION">COMMISSION_RECOGNITION</option>
              <option value="COMMISSION_REVERSAL">COMMISSION_REVERSAL</option>
              <option value="COMMISSION_RECEIVABLE">COMMISSION_RECEIVABLE</option>
              <option value="LATE_UNALLOCATED_CAPTURE">LATE_UNALLOCATED_CAPTURE</option>
              <option value="REFUND_SETTLEMENT">REFUND_SETTLEMENT</option>
              <option value="COMPENSATION_REFUND">COMPENSATION_REFUND</option>
              <option value="PAYMENT_CORRECTION_ADJUSTMENT">PAYMENT_CORRECTION_ADJUSTMENT</option>
              <option value="TRANSACTION_REVERSAL">TRANSACTION_REVERSAL</option>
            </select>
          </div>

          <FinanceSubNav />

          {error && <div className="mb-4 rounded-xl border border-red-200 bg-red-50 p-3 text-xs text-red-700">{error}</div>}

          {loading ? (
            <div className="h-48 rounded-xl bg-gray-200 animate-pulse" />
          ) : (
            <div className="space-y-6">
              <div className="rounded-xl border border-gray-200 bg-white p-5 shadow-sm">
                <h2 className="text-sm font-bold text-gray-900 mb-3">
                  Ledger Transactions ({transactions.length})
                </h2>
                {transactions.length === 0 ? (
                  <p className="text-xs text-gray-500">No ledger transactions posted yet.</p>
                ) : (
                  <div className="space-y-4">
                    {transactions.map((tx) => (
                      <div
                        key={tx.id}
                        data-testid={`ledger-tx-${tx.transactionType}`}
                        className="rounded-xl border border-gray-200 p-4 bg-gray-50/70"
                      >
                        <div className="flex items-center justify-between flex-wrap gap-2 mb-2">
                          <div className="flex items-center gap-2 flex-wrap">
                            <span className="rounded bg-indigo-100 text-indigo-800 px-2 py-0.5 text-[11px] font-bold">
                              {tx.transactionType}
                            </span>
                            <span className="rounded bg-emerald-100 text-emerald-800 px-2 py-0.5 text-[10px] font-bold">
                              {tx.status}
                            </span>
                            {tx.bookingReference && (
                              <span className="font-mono text-xs text-gray-700">Booking {tx.bookingReference}</span>
                            )}
                            {tx.tenantName && <span className="text-xs text-gray-500">• {tx.tenantName}</span>}
                          </div>
                          <span className="font-mono text-[11px] text-gray-500">
                            {tx.sourceEventType} • {new Date(tx.effectiveAt).toLocaleString()}
                          </span>
                        </div>
                        {tx.description && <p className="text-xs text-gray-600 mb-2">{tx.description}</p>}

                        <table className="min-w-full text-xs bg-white rounded-lg border border-gray-100 overflow-hidden">
                          <thead className="bg-gray-100 text-gray-600">
                            <tr>
                              <th className="px-3 py-1.5 text-left">Account</th>
                              <th className="px-3 py-1.5 text-left">Type</th>
                              <th className="px-3 py-1.5 text-right">Debit</th>
                              <th className="px-3 py-1.5 text-right">Credit</th>
                            </tr>
                          </thead>
                          <tbody className="divide-y divide-gray-100">
                            {tx.entries.map((e) => (
                              <tr key={e.id}>
                                <td className="px-3 py-1.5 font-mono">
                                  {e.accountCode} <span className="font-sans text-gray-500">({e.accountName})</span>
                                </td>
                                <td className="px-3 py-1.5">{e.accountType}</td>
                                <td className="px-3 py-1.5 text-right font-semibold text-gray-900">
                                  {e.direction === 'DEBIT' ? formatPaise(e.amountPaise) : '—'}
                                </td>
                                <td className="px-3 py-1.5 text-right font-semibold text-gray-900">
                                  {e.direction === 'CREDIT' ? formatPaise(e.amountPaise) : '—'}
                                </td>
                              </tr>
                            ))}
                          </tbody>
                        </table>
                      </div>
                    ))}
                  </div>
                )}
              </div>

              <div className="rounded-xl border border-gray-200 bg-white p-5 shadow-sm">
                <h2 className="text-sm font-bold text-gray-900 mb-3">Controlled Chart of Accounts ({accounts.length})</h2>
                <div className="overflow-x-auto max-h-80">
                  <table className="min-w-full text-xs">
                    <thead className="bg-gray-50 text-gray-600">
                      <tr>
                        <th className="px-3 py-2 text-left">Book</th>
                        <th className="px-3 py-2 text-left">Code</th>
                        <th className="px-3 py-2 text-left">Name</th>
                        <th className="px-3 py-2 text-left">Type</th>
                        <th className="px-3 py-2 text-left">Normal Balance</th>
                        <th className="px-3 py-2 text-left">Scope</th>
                      </tr>
                    </thead>
                    <tbody className="divide-y divide-gray-100">
                      {accounts.map((a) => (
                        <tr key={a.id}>
                          <td className="px-3 py-2 font-mono">{a.accountingBookCode}</td>
                          <td className="px-3 py-2 font-mono font-semibold">{a.accountCode}</td>
                          <td className="px-3 py-2">{a.accountName}</td>
                          <td className="px-3 py-2">{a.accountType}</td>
                          <td className="px-3 py-2">{a.normalBalance}</td>
                          <td className="px-3 py-2">{a.controlAccount ? 'Platform Control' : 'Tenant Scoped'}</td>
                        </tr>
                      ))}
                    </tbody>
                  </table>
                </div>
              </div>
            </div>
          )}
        </div>
      </main>
      <Footer />
    </div>
  );
}

export default function GeneralLedgerPage() {
  return (
    <ProtectedRoute allowedRoles={['VENUE_OWNER', 'FINANCE_MANAGER', 'PLATFORM_ADMIN']}>
      <GeneralLedgerContent />
    </ProtectedRoute>
  );
}
