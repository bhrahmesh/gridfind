'use client';

import React, { useEffect, useState, useCallback } from 'react';
import { downloadFinancialDocumentPdf, fetchBookingDocuments } from '@/lib/api/financial';
import type { FinancialDocumentDto } from '@/types/financial';
import { formatPaise } from '@/lib/calendar/timezone';

interface Props {
  bookingId: string;
  refreshKey?: string | number;
}

const STATUS_BADGE: Record<string, string> = {
  GENERATED: 'bg-emerald-100 text-emerald-800 border-emerald-200',
  PENDING: 'bg-amber-100 text-amber-800 border-amber-200',
  GENERATING: 'bg-blue-100 text-blue-800 border-blue-200',
  FAILED: 'bg-red-100 text-red-800 border-red-200',
  VOIDED: 'bg-gray-100 text-gray-600 border-gray-200',
};

export function BookingDocumentsPanel({ bookingId, refreshKey }: Props) {
  const [docs, setDocs] = useState<FinancialDocumentDto[]>([]);
  const [loading, setLoading] = useState(true);
  const [downloadingId, setDownloadingId] = useState<string | null>(null);
  const [errMsg, setErrMsg] = useState<string | null>(null);

  const loadDocs = useCallback(async () => {
    if (!bookingId) return;
    const res = await fetchBookingDocuments(bookingId);
    if (res.ok && res.data) {
      setDocs(res.data);
    }
    setLoading(false);
  }, [bookingId]);

  useEffect(() => {
    loadDocs();
  }, [loadDocs, refreshKey]);

  const handleDownload = async (doc: FinancialDocumentDto) => {
    setDownloadingId(doc.id);
    setErrMsg(null);
    const res = await downloadFinancialDocumentPdf(doc.id, doc.documentNumber);
    setDownloadingId(null);
    if (!res.ok) {
      setErrMsg(res.error);
    }
  };

  if (loading || docs.length === 0) {
    return null;
  }

  return (
    <div
      data-testid="booking-documents-panel"
      className="rounded-xl border border-gray-200 bg-white p-4 shadow-sm space-y-3"
    >
      <div className="flex items-center justify-between">
        <div>
          <h3 className="text-sm font-bold text-gray-900">Receipts & Financial Documents</h3>
          <p className="text-[11px] text-gray-500">Non-tax payment & refund receipts (GST invoicing disabled by default)</p>
        </div>
        <button
          type="button"
          onClick={loadDocs}
          className="text-xs font-medium text-brand-600 hover:underline"
        >
          Refresh
        </button>
      </div>

      {errMsg && (
        <div className="rounded-lg border border-red-200 bg-red-50 px-3 py-2 text-xs text-red-700">
          {errMsg}
        </div>
      )}

      <div className="space-y-2">
        {docs.map((doc) => (
          <div
            key={doc.id}
            data-testid={`booking-doc-${doc.documentType}`}
            className="flex items-center justify-between gap-3 rounded-lg border border-gray-100 bg-gray-50 px-3 py-2.5"
          >
            <div className="min-w-0">
              <div className="flex items-center gap-2 flex-wrap">
                <span className="text-xs font-bold text-gray-900">
                  {doc.documentType.replace(/_/g, ' ')}
                </span>
                <span className="font-mono text-[11px] text-gray-600">{doc.documentNumber}</span>
                <span
                  className={`rounded-full border px-2 py-0.5 text-[10px] font-semibold ${
                    STATUS_BADGE[doc.documentStatus] || 'bg-gray-100 text-gray-700 border-gray-200'
                  }`}
                >
                  {doc.documentStatus}
                </span>
                <span className="rounded bg-slate-100 px-1.5 py-0.5 text-[10px] font-medium text-slate-700">
                  {doc.verificationLabel}
                </span>
              </div>
              <div className="mt-1 text-[11px] text-gray-500">
                Amount: <strong className="text-gray-800">{formatPaise(doc.totalAmountPaise)}</strong> •{' '}
                {doc.taxDocument ? 'Tax Invoice' : 'Non-tax acknowledgement'}
              </div>
            </div>

            {doc.documentStatus === 'GENERATED' ? (
              <button
                type="button"
                disabled={downloadingId === doc.id}
                onClick={() => handleDownload(doc)}
                data-testid={`download-doc-${doc.documentNumber}`}
                className="shrink-0 rounded-lg bg-brand-600 px-3 py-1.5 text-xs font-semibold text-white hover:bg-brand-700 disabled:opacity-50"
              >
                {downloadingId === doc.id ? 'Downloading...' : 'Download PDF'}
              </button>
            ) : (
              <span className="shrink-0 text-[11px] font-medium text-gray-500">
                {doc.documentStatus === 'FAILED' ? 'Retry needed' : 'Generating...'}
              </span>
            )}
          </div>
        ))}
      </div>
    </div>
  );
}
