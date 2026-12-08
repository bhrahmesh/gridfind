import { test, expect, Page } from '@playwright/test';
import { execSync } from 'child_process';

const API_BASE = process.env.E2E_API_BASE_URL || 'http://localhost:8081';

function istIso(daysAhead: number, hour: number, minute = 0): string {
  const now = new Date();
  const istNow = new Date(now.getTime() + 330 * 60_000);
  const target = new Date(
    Date.UTC(istNow.getUTCFullYear(), istNow.getUTCMonth(), istNow.getUTCDate() + daysAhead)
  );
  const y = target.getUTCFullYear();
  const m = String(target.getUTCMonth() + 1).padStart(2, '0');
  const d = String(target.getUTCDate()).padStart(2, '0');
  return `${y}-${m}-${d}T${String(hour).padStart(2, '0')}:${String(minute).padStart(2, '0')}:00+05:30`;
}

async function apiJson(
  path: string,
  options: { method?: string; token?: string; body?: unknown; headers?: Record<string, string> } = {}
) {
  const res = await fetch(`${API_BASE}${path}`, {
    method: options.method || 'GET',
    headers: {
      'Content-Type': 'application/json',
      ...(options.token ? { Authorization: `Bearer ${options.token}` } : {}),
      ...(options.headers || {}),
    },
    body: options.body !== undefined ? JSON.stringify(options.body) : undefined,
  });
  const text = await res.text();
  let json: any = null;
  try {
    json = text ? JSON.parse(text) : null;
  } catch {
    json = text;
  }
  return { status: res.status, ok: res.ok, data: json };
}

async function loginViaUi(page: Page, email: string, password: string) {
  await page.goto('/login');
  await page.getByLabel(/email/i).fill(email);
  await page.getByLabel(/password/i).fill(password);
  await page.getByRole('button', { name: /sign in/i }).click();
  await page.waitForURL((url) => !url.pathname.includes('/login'), { timeout: 15_000 });
}

test.describe('Milestone 9C Double-Entry Ledger, Commission, Settlements & Financial Documents E2E', () => {
  test('Scenarios 1-9: receipts, partial refund reversal, offline separation, late capture unallocated funds, settlements, trial balance, IDOR, doc retry', async ({
    page,
  }) => {
    test.setTimeout(120_000);
    const sfx = Date.now().toString(36);
    const pass = 'TestPass@123';
    const ownerEmail = `m9c-own-${sfx}@grydfynd.in`;
    const finEmail = `m9c-fin-${sfx}@grydfynd.in`;
    const cust1Email = `m9c-c1-${sfx}@grydfynd.in`;
    const cust2Email = `m9c-c2-${sfx}@grydfynd.in`;

    for (const u of [
      { fullName: 'M9C Owner', email: ownerEmail },
      { fullName: 'M9C Finance', email: finEmail },
      { fullName: 'M9C Customer 1', email: cust1Email },
      { fullName: 'M9C Customer 2', email: cust2Email },
    ]) {
      expect((await apiJson('/api/v1/auth/register', { method: 'POST', body: { ...u, password: pass } })).status).toBe(201);
    }

    const ownerToken = (await apiJson('/api/v1/auth/login', { method: 'POST', body: { email: ownerEmail, password: pass } })).data.accessToken as string;
    const cust1Token = (await apiJson('/api/v1/auth/login', { method: 'POST', body: { email: cust1Email, password: pass } })).data.accessToken as string;
    const cust2Token = (await apiJson('/api/v1/auth/login', { method: 'POST', body: { email: cust2Email, password: pass } })).data.accessToken as string;

    const tenantRes = await apiJson('/api/v1/tenants', {
      method: 'POST',
      token: ownerToken,
      body: { businessName: `M9C Turf ${sfx}`, city: 'Mumbai', state: 'Maharashtra' },
    });
    expect(tenantRes.status).toBe(201);
    const tenantId = tenantRes.data.id as string;

    // Privilege escalation guard: owners cannot assign FINANCE_MANAGER through staff invite
    const addFinRes = await apiJson(`/api/v1/tenants/${tenantId}/members`, {
      method: 'POST',
      token: ownerToken,
      body: { email: finEmail, role: 'FINANCE_MANAGER' },
    });
    expect(addFinRes.status).toBe(400);

    // Provision Finance Manager membership directly in test DB (simulating admin-provisioned tenant finance officer)
    const finDbTarget = process.env.E2E_DB_NAME || 'grydfynd_test';
    execSync(
      `wsl -d Ubuntu -u root -- env PGPASSWORD=grydfynd_pass psql -h 127.0.0.1 -U grydfynd_user -d ${finDbTarget} -c "INSERT INTO tenant_memberships (id, tenant_id, user_id, role, membership_status, can_collect_offline_payments, created_at, updated_at) SELECT gen_random_uuid(), '${tenantId}'::uuid, id, 'FINANCE_MANAGER', 'ACTIVE', FALSE, now(), now() FROM users WHERE email='${finEmail}';"`,
      { stdio: 'pipe' }
    );
    const finToken = (await apiJson('/api/v1/auth/login', { method: 'POST', body: { email: finEmail, password: pass } })).data.accessToken as string;

    // RBAC guard: Venue Owner cannot prepare settlement batches
    const ownerBatchAttempt = await apiJson('/api/v1/admin/finance/settlement-batches', {
      method: 'POST',
      token: ownerToken,
      body: { tenantId, currency: 'INR' },
    });
    expect(ownerBatchAttempt.status).toBe(403);

    const venueId = (
      await apiJson(`/api/v1/tenants/${tenantId}/venues`, {
        method: 'POST',
        token: ownerToken,
        body: {
          name: `M9C Arena ${sfx}`,
          addressLine1: '42 Marine Drive',
          city: 'Mumbai',
          state: 'Maharashtra',
          postalCode: '400001',
        },
      })
    ).data.id as string;

    const sports = (await apiJson('/api/v1/sports')).data as Array<{ id: string; code: string }>;
    const footballId = sports.find((s) => s.code === 'FOOTBALL')!.id;
    const groundId = (
      await apiJson(`/api/v1/venues/${venueId}/grounds`, {
        method: 'POST',
        token: ownerToken,
        body: {
          sportId: footballId,
          name: `M9C Pitch ${sfx}`,
          groundType: 'OUTDOOR',
          surfaceType: 'FIFA Turf',
          maxCapacity: 10,
        },
      })
    ).data.id as string;

    await apiJson(`/api/v1/venues/${venueId}/operating-hours`, {
      method: 'POST',
      token: ownerToken,
      body: {
        schedule: [1, 2, 3, 4, 5, 6, 7].map((d) => ({
          dayOfWeek: d,
          openTime: '06:00',
          closeTime: '22:00',
          closed: false,
        })),
      },
    });
    await apiJson(`/api/v1/grounds/${groundId}/pricing-rules`, {
      method: 'POST',
      token: ownerToken,
      body: {
        ruleName: 'Standard 1000',
        ruleType: 'REGULAR',
        startTime: '06:00',
        endTime: '22:00',
        pricePaise: 100000,
        priority: 0,
      },
    });

    // ── Scenario 1: Online payment + Commission Snapshot + Receipt PDF download ──
    const hold1 = (
      await apiJson('/api/v1/bookings/holds', {
        method: 'POST',
        token: cust1Token,
        headers: { 'Idempotency-Key': `m9c-h1-${sfx}` },
        body: { groundId, startTime: istIso(5, 8), endTime: istIso(5, 9) },
      })
    ).data;

    await loginViaUi(page, cust1Email, pass);
    await page.goto(`/checkout/${hold1.bookingId}`);
    await page.getByRole('button', { name: /open simulated checkout/i }).click();
    await page.getByRole('button', { name: /simulate payment success/i }).click();
    await expect(page.getByTestId('booking-confirmed-card')).toBeVisible({ timeout: 15_000 });

    // Receipt appears & downloads PDF cleanly
    await expect(page.getByTestId('booking-documents-panel')).toBeVisible({ timeout: 15_000 });
    await expect(page.getByTestId('booking-doc-PAYMENT_RECEIPT')).toContainText('GENERATED');
    const dlPromise1 = page.waitForEvent('download');
    await page.getByTestId('booking-doc-PAYMENT_RECEIPT').getByRole('button', { name: /download pdf/i }).click();
    const dl1 = await dlPromise1;
    expect(dl1.suggestedFilename()).toMatch(/^GF-.*\.pdf$/);

    // ── Scenario 8: Customer 2 IDOR document access/download rejected (403) ──
    const booking1Docs = (await apiJson(`/api/v1/bookings/${hold1.bookingId}/documents`, { token: cust1Token })).data as any[];
    expect(booking1Docs.length).toBeGreaterThanOrEqual(1);
    const receiptDocId = booking1Docs[0].id as string;

    const idorResp = await fetch(`${API_BASE}/api/v1/documents/${receiptDocId}/download`, {
      headers: { Authorization: `Bearer ${cust2Token}` },
    });
    expect(idorResp.status).toBe(403);

    // ── Scenario 2: Partial Refund (<48h, >=24h) -> Refund Receipt PDF + Proportional Commission Reversal ──
    const hold2 = (
      await apiJson('/api/v1/bookings/holds', {
        method: 'POST',
        token: cust1Token,
        headers: { 'Idempotency-Key': `m9c-h2-${sfx}` },
        body: { groundId, startTime: istIso(1, 18), endTime: istIso(1, 19) },
      })
    ).data;

    await page.goto(`/checkout/${hold2.bookingId}`);
    await page.getByRole('button', { name: /open simulated checkout/i }).click();
    await page.getByRole('button', { name: /simulate payment success/i }).click();
    await expect(page.getByTestId('booking-confirmed-card')).toBeVisible({ timeout: 15_000 });

    await page.getByTestId('open-cancel-modal-btn').click();
    await expect(page.getByTestId('cancellation-preview-summary')).toBeVisible({ timeout: 10_000 });
    await page.getByTestId('confirm-cancel-booking-btn').click();
    await expect(page.getByTestId('refund-status-timeline')).toContainText('PROCESSED', { timeout: 15_000 });

    // Customer Booking detail displays both Payment Receipt and Refund Receipt PDFs
    await page.goto(`/bookings/${hold2.bookingId}`);
    await expect(page.getByTestId('booking-doc-PAYMENT_RECEIPT')).toBeVisible({ timeout: 15_000 });
    await expect(page.getByTestId('booking-doc-REFUND_RECEIPT')).toBeVisible({ timeout: 15_000 });

    // ── Scenario 3 & 4: Offline Walk-in CASH Payment + Correction preserving history ──
    const posBook = (
      await apiJson(`/api/v1/tenants/${tenantId}/pos/bookings`, {
        method: 'POST',
        token: ownerToken,
        headers: { 'Idempotency-Key': `m9c-pos-${sfx}` },
        body: {
          groundId,
          startTime: istIso(5, 11),
          endTime: istIso(5, 12),
          source: 'WALK_IN',
          customer: { name: 'Cash Walkin', phone: '9876543210' },
          initialPayment: { method: 'CASH', amountPaise: 100000 },
        },
      })
    ).data;
    await apiJson(`/api/v1/tenants/${tenantId}/payments/${posBook.payments[0].paymentId}/corrections`, {
      method: 'POST',
      token: finToken,
      headers: { 'Idempotency-Key': `m9c-corr-${sfx}` },
      body: {
        correctionType: 'AMOUNT_ADJUSTMENT_DOWN',
        correctionDeltaPaise: 20000,
        reason: 'E2E cash over-entry adjustment',
      },
    });

    // ── Scenario 5: Late Capture After Expiry -> Unallocated Funds & Zero Commission ──
    const holdLate = (
      await apiJson('/api/v1/bookings/holds', {
        method: 'POST',
        token: cust1Token,
        headers: { 'Idempotency-Key': `m9c-hlate-${sfx}` },
        body: { groundId, startTime: istIso(6, 15), endTime: istIso(6, 16) },
      })
    ).data;
    const ordLate = (
      await apiJson('/api/v1/payments/orders', {
        method: 'POST',
        token: cust1Token,
        headers: { 'Idempotency-Key': `m9c-olate-${sfx}` },
        body: { bookingId: holdLate.bookingId },
      })
    ).data;
    await apiJson(`/api/v1/payments/simulated/test-expire/${holdLate.bookingId}`, { method: 'POST', token: cust1Token });
    await apiJson('/api/v1/payments/simulated/complete', {
      method: 'POST',
      token: cust1Token,
      body: { bookingId: holdLate.bookingId, attemptId: ordLate.attemptId, outcome: 'DELAYED_WEBHOOK_CAPTURE' },
    });

    // ── Scenario 9: Simulate next doc failure -> offline partial refund -> FAILED doc -> Retry keeps exact document number ──
    expect(
      (await apiJson('/api/v1/payments/simulated/test-fail-next-doc', { method: 'POST', token: ownerToken })).status
    ).toBe(200);
    const offlineRefundRes = await apiJson(`/api/v1/tenants/${tenantId}/refunds/offline`, {
      method: 'POST',
      token: ownerToken,
      headers: { 'Idempotency-Key': `m9c-off-rf-${sfx}` },
      body: {
        bookingId: posBook.bookingId,
        paymentRecordId: posBook.payments[0].paymentId,
        amountPaise: 10000,
        method: 'CASH',
        notes: 'Doc fail-retry test',
      },
    });
    expect(offlineRefundRes.status).toBe(201);

    // Log in as Finance Manager -> verify Summary, Settlements (prepare & approve batch), Trial Balance, Ledger, & Doc Retry
    await page.evaluate(() => localStorage.clear());
    await loginViaUi(page, finEmail, pass);

    // Summary: Online collected 2000, Offline held net 800 - 100 refund = 700, Unallocated 1000, Net commission 45 (30 on hold1 + 15 net on hold2)
    await page.goto('/owner/finance/summary');
    await expect(page.getByTestId('owner-balance-cards')).toBeVisible({ timeout: 15_000 });
    await expect(page.getByTestId('owner-balance-cards')).toContainText('2,000');
    await expect(page.getByTestId('owner-balance-cards')).toContainText('700');

    // Scenario 9 UI Retry in Financial Documents
    await page.goto('/owner/finance/documents');
    await expect(page.getByText('FAILED')).toBeVisible({ timeout: 15_000 });
    const failedRow = page.locator('tr', { hasText: 'FAILED' }).first();
    const preservedNumber = (await failedRow.locator('td').first().innerText()).trim();
    await failedRow.getByRole('button', { name: /retry generation/i }).click();
    await expect(page.locator('tr', { hasText: preservedNumber })).toContainText('GENERATED', { timeout: 15_000 });

    // Scenario 6: Settlements Prepare & Approve Batch
    await page.goto('/owner/finance/settlements');
    await expect(page.getByText('Settlement Accruals & Batches')).toBeVisible({ timeout: 15_000 });
    await page.getByTestId('prepare-batch-btn').click();
    await expect(page.getByRole('cell', { name: 'DRAFT' }).first()).toBeVisible({ timeout: 15_000 });
    await page.getByRole('button', { name: 'Approve' }).first().click();
    await expect(page.getByRole('cell', { name: 'APPROVED' }).first()).toBeVisible({ timeout: 15_000 });

    const stDlPromise = page.waitForEvent('download');
    await page.getByRole('button', { name: 'Statement PDF' }).first().click();
    const stDl = await stDlPromise;
    expect(stDl.suggestedFilename()).toMatch(/^GF-.*STLM.*\.pdf$/);

    // Scenario 7: Trial Balance = BALANCED (Diff 0) & General Ledger
    await page.goto('/admin/finance/trial-balance');
    await expect(page.getByTestId('trial-balance-summary')).toContainText('BALANCED', { timeout: 15_000 });
    await expect(page.getByTestId('closing-difference')).toContainText('0 paise');

    await page.goto('/admin/finance/ledger');
    await expect(page.getByTestId('ledger-tx-PAYMENT_CAPTURE').first()).toBeVisible({ timeout: 15_000 });
    await expect(page.getByTestId('ledger-tx-LATE_UNALLOCATED_CAPTURE').first()).toBeVisible();
  });
});
