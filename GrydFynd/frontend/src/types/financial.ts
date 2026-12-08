export type AccountType = 'ASSET' | 'LIABILITY' | 'REVENUE' | 'EXPENSE' | 'EQUITY';
export type NormalBalance = 'DEBIT' | 'CREDIT';
export type EntryDirection = 'DEBIT' | 'CREDIT';

export type LedgerTransactionType =
  | 'PAYMENT_CAPTURE'
  | 'OFFLINE_COLLECTION_NOOP'
  | 'LATE_UNALLOCATED_CAPTURE'
  | 'COMMISSION_RECOGNITION'
  | 'COMMISSION_REVERSAL'
  | 'COMMISSION_RECEIVABLE'
  | 'REFUND_SETTLEMENT'
  | 'COMPENSATION_REFUND'
  | 'OFFLINE_REFUND_NOOP'
  | 'PAYMENT_CORRECTION_ADJUSTMENT'
  | 'TRANSACTION_REVERSAL';

export type FinancialPostingStatus = 'PENDING' | 'PROCESSING' | 'POSTED' | 'FAILED' | 'MANUAL_REVIEW' | 'NOOP';
export type CommissionSnapshotStatus = 'ESTIMATED' | 'RECOGNIZED' | 'PARTIALLY_REVERSED' | 'FULLY_REVERSED' | 'NOT_APPLICABLE' | 'UNCLASSIFIED';
export type SettlementEligibilityStatus = 'PENDING_ELIGIBILITY' | 'ELIGIBLE' | 'IN_BATCH' | 'APPROVED_BATCH' | 'HOLD_DISPUTE' | 'NOT_SETTLEABLE';
export type SettlementBatchStatus = 'DRAFT' | 'UNDER_REVIEW' | 'APPROVED' | 'CANCELLED';

export type FinancialDocumentType =
  | 'PAYMENT_RECEIPT'
  | 'REFUND_RECEIPT'
  | 'COMMISSION_STATEMENT'
  | 'SETTLEMENT_STATEMENT'
  | 'ADVANCE_RECEIPT'
  | 'TAX_INVOICE'
  | 'CREDIT_NOTE';

export type FinancialDocumentStatus = 'PENDING' | 'GENERATING' | 'GENERATED' | 'FAILED' | 'VOIDED';

export interface LedgerAccountDto {
  id: string;
  accountingBookCode: string;
  tenantId: string | null;
  accountCode: string;
  accountName: string;
  accountType: AccountType;
  normalBalance: NormalBalance;
  currency: string;
  controlAccount: boolean;
  active: boolean;
}

export interface LedgerEntryDto {
  id: string;
  accountId: string;
  accountCode: string;
  accountName: string;
  accountType: AccountType;
  direction: EntryDirection;
  amountPaise: number;
  currency: string;
  description: string | null;
}

export interface LedgerTransactionDto {
  id: string;
  accountingBookCode: string;
  tenantId: string | null;
  tenantName: string | null;
  status: string;
  transactionType: LedgerTransactionType;
  sourceEventType: string;
  sourceEventId: string;
  postingPurpose: string;
  postingRuleVersion: number;
  bookingId: string | null;
  bookingReference: string | null;
  paymentRecordId: string | null;
  refundId: string | null;
  currency: string;
  description: string | null;
  reversalOfTransactionId: string | null;
  effectiveAt: string;
  postedAt: string | null;
  entries: LedgerEntryDto[];
}

export interface FinancialPostingEventDto {
  id: string;
  eventType: string;
  sourceId: string;
  postingPurpose: string;
  tenantId: string | null;
  bookingId: string | null;
  status: FinancialPostingStatus;
  attemptCount: number;
  maxAttempts: number;
  nextAttemptAt: string;
  ledgerTransactionId: string | null;
  lastErrorCode: string | null;
  lastErrorMessage: string | null;
  postedAt: string | null;
  createdAt: string;
}

export interface CommissionPolicyDto {
  id: string;
  tenantId: string | null;
  policyCode: string;
  policyVersion: number;
  rateBasisPoints: number;
  applicablePaymentSources: string;
  recognitionEvent: string;
  refundReversalPolicy: string;
  testFixture: boolean;
  active: boolean;
  effectiveFrom: string;
  effectiveUntil: string | null;
}

export interface CommissionSnapshotDto {
  id: string;
  bookingId: string;
  bookingReference: string;
  paymentRecordId: string;
  tenantId: string;
  policyVersion: number;
  rateBasisPoints: number;
  calculationBasis: string;
  applicablePaymentSources: string;
  eligibleAmountPaise: number;
  commissionAmountPaise: number;
  recognizedCommissionPaise: number;
  reversedCommissionPaise: number;
  netCommissionPaise: number;
  status: CommissionSnapshotStatus;
  currency: string;
  recognitionEvent: string;
  refundReversalPolicy: string;
  createdAt: string;
}

export interface SettlementAccrualDto {
  id: string;
  tenantId: string;
  bookingId: string;
  bookingReference: string;
  paymentRecordId: string;
  ledgerTransactionId: string | null;
  currency: string;
  grossAmountPaise: number;
  commissionDeductedPaise: number;
  refundDeductedPaise: number;
  netAccrualPaise: number;
  eligibilityStatus: SettlementEligibilityStatus;
  eligibilityReason: string | null;
  eligibleAt: string | null;
  createdAt: string;
}

export interface SettlementBatchItemDto {
  id: string;
  settlementAccrualId: string;
  bookingId: string;
  bookingReference: string;
  allocatedNetPaise: number;
  currency: string;
  active: boolean;
}

export interface SettlementBatchDto {
  id: string;
  batchNumber: string;
  tenantId: string;
  tenantName: string;
  currency: string;
  periodStart: string;
  periodEnd: string;
  grossEligibleAmountPaise: number;
  deductionsPaise: number;
  netSettlementAmountPaise: number;
  status: SettlementBatchStatus;
  reviewNotes: string | null;
  approvedAt: string | null;
  cancelledAt: string | null;
  createdAt: string;
  items: SettlementBatchItemDto[];
}

export interface OwnerBalanceSummary {
  tenantId: string;
  currency: string;
  platformCollectedGrossPaise: number;
  ownerHeldOfflineNetPaise: number;
  unallocatedCustomerFundsPaise: number;
  commissionRecognizedPaise: number;
  commissionReversedPaise: number;
  netCommissionPaise: number;
  ownerPayableBalancePaise: number;
  ownerCommissionReceivableBalancePaise: number;
  pendingEligibilityAccrualPaise: number;
  eligibleSettlementPaise: number;
  inBatchSettlementPaise: number;
  approvedBatchSettlementPaise: number;
  unresolvedPostingCount: number;
}

export interface FinancialDocumentDto {
  id: string;
  tenantId: string;
  tenantName: string;
  documentType: FinancialDocumentType;
  documentNumber: string;
  documentStatus: FinancialDocumentStatus;
  taxDocument: boolean;
  verificationLabel: string;
  sourceEventType: string;
  sourceEventId: string;
  bookingId: string | null;
  paymentRecordId: string | null;
  refundId: string | null;
  settlementBatchId: string | null;
  currency: string;
  totalAmountPaise: number;
  storageReference: string | null;
  contentChecksum: string | null;
  fileSizeBytes: number | null;
  issuedAt: string;
  generatedAt: string | null;
  documentSnapshot: string;
}

export interface TrialBalanceLine {
  accountId: string;
  accountCode: string;
  accountName: string;
  accountType: string;
  normalBalance: string;
  tenantId: string | null;
  currency: string;
  openingDebitPaise: number;
  openingCreditPaise: number;
  openingNetBalancePaise: number;
  periodDebitPaise: number;
  periodCreditPaise: number;
  closingDebitPaise: number;
  closingCreditPaise: number;
  closingNetBalancePaise: number;
}

export interface TrialBalanceReport {
  accountingBookCode: string;
  currency: string;
  tenantId: string | null;
  from: string | null;
  to: string | null;
  totalOpeningDebitsPaise: number;
  totalOpeningCreditsPaise: number;
  totalPeriodDebitsPaise: number;
  totalPeriodCreditsPaise: number;
  totalClosingDebitsPaise: number;
  totalClosingCreditsPaise: number;
  closingDifferencePaise: number;
  balanced: boolean;
  accounts: TrialBalanceLine[];
}

export interface AccountingIntegrityReport {
  currency: string;
  trialBalanceBalanced: boolean;
  trialBalanceDifferencePaise: number;
  unbalancedTransactionCount: number;
  pendingPostingEventCount: number;
  failedPostingEventCount: number;
  oldestUnpostedEventAgeSeconds: number;
  unpostedRecordedPaymentCount: number;
  unpostedProcessedRefundCount: number;
  pendingDocumentJobCount: number;
  failedDocumentJobCount: number;
  commissionDiscrepancyCount: number;
  settlementDiscrepancyCount: number;
  clean: boolean;
}

export interface BackfillReport {
  dryRun: boolean;
  inventoriedPayments: number;
  onlinePaymentsMatched: number;
  latePaymentsMatched: number;
  offlinePaymentsMatched: number;
  processedRefundsMatched: number;
  skippedNonFinalRecords: number;
  unclassifiedHistoricalCommissionCount: number;
  newlyPostedTransactions: number;
  newlyMarkedNoopEvents: number;
  trialBalanceBalancedAfterRun: boolean;
}

export interface PagedResponse<T> {
  content: T[];
  totalElements: number;
  totalPages: number;
  number: number;
  size: number;
}
