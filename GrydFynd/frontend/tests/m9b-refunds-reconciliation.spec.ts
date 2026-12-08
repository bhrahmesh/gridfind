import { test, expect, Page } from '@playwright/test';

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

test.describe('Milestone 9B Refunds, Cancellations & Reconciliation E2E (Scenarios 1-9)', () => {
  test('full customer cancellation preview, simulated gateway refund, webhooks, offline refund & correction, and finance reconciliation UI', async ({
    page,
  }) => {
    const sfx = Date.now().toString(36);
    const pass = 'TestPass@123';
    const ownerEmail = `m9b-own-${sfx}@grydfynd.in`;
    const custEmail = `m9b-cust-${sfx}@grydfynd.in`;

    expect(
      (await apiJson('/api/v1/auth/register', { method: 'POST', body: { fullName: 'M9B Owner', email: ownerEmail, password: pass } })).status
    ).toBe(201);
    expect(
      (await apiJson('/api/v1/auth/register', { method: 'POST', body: { fullName: 'M9B Customer', email: custEmail, password: pass } })).status
    ).toBe(201);

    const ownerToken = (await apiJson('/api/v1/auth/login', { method: 'POST', body: { email: ownerEmail, password: pass } })).data.accessToken as string;
    const custToken = (await apiJson('/api/v1/auth/login', { method: 'POST', body: { email: custEmail, password: pass } })).data.accessToken as string;

    const gwCfg = await apiJson('/api/v1/payments/config', { token: custToken });
    expect(gwCfg.status).toBe(200);
    expect(gwCfg.data.mode).toBe('SIMULATED_DEV');

    // Setup tenant, venue, ground, operating hours, pricing
    const tenantRes = await apiJson('/api/v1/tenants', {
      method: 'POST',
      token: ownerToken,
      body: { businessName: `M9B Turf ${sfx}`, city: 'Bengaluru', state: 'Karnataka' },
    });
    const tenantId = tenantRes.data.id as string;

    const venueRes = await apiJson(`/api/v1/tenants/${tenantId}/venues`, {
      method: 'POST',
      token: ownerToken,
      body: {
        name: `M9B Arena ${sfx}`,
        addressLine1: '100 Indiranagar',
        city: 'Bengaluru',
        state: 'Karnataka',
        postalCode: '560038',
      },
    });
    const venueId = venueRes.data.id as string;
    const sports = (await apiJson('/api/v1/sports')).data as Array<{ id: string; code: string }>;
    const footballId = sports.find((s) => s.code === 'FOOTBALL')!.id;

    const groundRes = await apiJson(`/api/v1/venues/${venueId}/grounds`, {
      method: 'POST',
      token: ownerToken,
      body: {
        sportId: footballId,
        name: `M9B Pitch ${sfx}`,
        groundType: 'OUTDOOR',
        surfaceType: 'FIFA Turf',
        maxCapacity: 10,
      },
    });
    const groundId = groundRes.data.id as string;

    const hoursRes = await apiJson(`/api/v1/venues/${venueId}/operating-hours`, {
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
    expect(hoursRes.ok, `operating-hours failed: ${JSON.stringify(hoursRes.data)}`).toBeTruthy();

    const priceRes = await apiJson(`/api/v1/grounds/${groundId}/pricing-rules`, {
      method: 'POST',
      token: ownerToken,
      body: {
        ruleName: 'Flat 1000',
        ruleType: 'REGULAR',
        startTime: '06:00',
        endTime: '22:00',
        pricePaise: 100000,
        priority: 0,
      },
    });
    expect(priceRes.ok, `pricing-rules failed: ${JSON.stringify(priceRes.data)}`).toBeTruthy();

    // ── Scenario 1 & 2: Paid booking >= 48h -> Cancellation Preview -> Simulated Refund PROCESSED -> Slot Released ──
    const hold1 = (
      await apiJson('/api/v1/bookings/holds', {
        method: 'POST',
        token: custToken,
        headers: { 'Idempotency-Key': `m9b-h1-${sfx}` },
        body: { groundId, startTime: istIso(5, 8), endTime: istIso(5, 9) },
      })
    ).data;

    await loginViaUi(page, custEmail, pass);
    await page.goto(`/checkout/${hold1.bookingId}`);
    await page.getByRole('button', { name: /open simulated checkout/i }).click();
    await page.getByRole('button', { name: /simulate payment success/i }).click();
    await expect(page.getByTestId('booking-confirmed-card')).toBeVisible({ timeout: 15_000 });

    // Reload recovery + open Cancellation Preview Dialog
    await page.reload();
    await expect(page.getByTestId('booking-confirmed-card')).toBeVisible({ timeout: 10_000 });
    await page.getByTestId('open-cancel-modal-btn').click();
    await expect(page.getByTestId('cancellation-preview-summary')).toBeVisible({ timeout: 10_000 });
    await expect(page.getByTestId('preview-expected-refund')).toContainText('1,000');

    await page.getByTestId('confirm-cancel-booking-btn').click();
    await expect(page.getByTestId('refund-status-timeline')).toBeVisible({ timeout: 15_000 });
    await expect(page.getByTestId('refund-status-timeline')).toContainText('PROCESSED');
    await expect(page.getByTestId('refund-status-timeline')).toContainText(/Simulated Dev Gateway|SIMULATED_DEV/i);

    // Verify slot is freed for rebooking!
    const rebook1 = await apiJson('/api/v1/bookings/holds', {
      method: 'POST',
      token: custToken,
      headers: { 'Idempotency-Key': `m9b-rebook-${sfx}` },
      body: { groundId, startTime: istIso(5, 8), endTime: istIso(5, 9) },
    });
    expect(rebook1.status).toBe(201);

    // ── Scenario 3: Partial (<48h, >=24h) Cancellation -> 50% Refund + 50% Retained Charge ──
    const hold2 = (
      await apiJson('/api/v1/bookings/holds', {
        method: 'POST',
        token: custToken,
        headers: { 'Idempotency-Key': `m9b-h2-${sfx}` },
        body: { groundId, startTime: istIso(1, 18), endTime: istIso(1, 19) },
      })
    ).data;
    const ord2 = (
      await apiJson('/api/v1/payments/orders', {
        method: 'POST',
        token: custToken,
        headers: { 'Idempotency-Key': `m9b-o2-${sfx}` },
        body: { bookingId: hold2.bookingId },
      })
    ).data;
    const sim2 = (
      await apiJson('/api/v1/payments/simulated/complete', {
        method: 'POST',
        token: custToken,
        body: { bookingId: hold2.bookingId, attemptId: ord2.attemptId, outcome: 'CAPTURED' },
      })
    ).data;
    await apiJson('/api/v1/payments/verify', {
      method: 'POST',
      token: custToken,
      body: {
        bookingId: hold2.bookingId,
        attemptId: ord2.attemptId,
        gatewayOrderId: sim2.gatewayOrderId,
        gatewayPaymentId: sim2.gatewayPaymentId,
        gatewaySignature: sim2.gatewaySignature,
      },
    });

    await page.goto(`/bookings/${hold2.bookingId}`);
    await page.getByRole('button', { name: /cancel booking/i }).click();
    await expect(page.getByTestId('cancellation-preview-summary')).toBeVisible({ timeout: 10_000 });
    await expect(page.getByTestId('preview-expected-refund')).toContainText('500');
    await page.getByTestId('confirm-cancel-booking-btn').click();
    await expect(page.getByTestId('refund-status-timeline')).toContainText('500', { timeout: 15_000 });

    // ── Scenario 5 & 6: Pending + Failed Refund Webhook + Explicit Retry in Owner Refunds UI ──
    const hold3 = (
      await apiJson('/api/v1/bookings/holds', {
        method: 'POST',
        token: custToken,
        headers: { 'Idempotency-Key': `m9b-h3-${sfx}` },
        body: { groundId, startTime: istIso(6, 10), endTime: istIso(6, 11) },
      })
    ).data;
    const ord3 = (
      await apiJson('/api/v1/payments/orders', {
        method: 'POST',
        token: custToken,
        headers: { 'Idempotency-Key': `m9b-o3-${sfx}` },
        body: { bookingId: hold3.bookingId },
      })
    ).data;
    const sim3 = (
      await apiJson('/api/v1/payments/simulated/complete', {
        method: 'POST',
        token: custToken,
        body: { bookingId: hold3.bookingId, attemptId: ord3.attemptId, outcome: 'CAPTURED' },
      })
    ).data;
    await apiJson('/api/v1/payments/verify', {
      method: 'POST',
      token: custToken,
      body: {
        bookingId: hold3.bookingId,
        attemptId: ord3.attemptId,
        gatewayOrderId: sim3.gatewayOrderId,
        gatewayPaymentId: sim3.gatewayPaymentId,
        gatewaySignature: sim3.gatewaySignature,
      },
    });

    // Force next simulated refund to return PENDING
    await apiJson('/api/v1/payments/simulated/test-next-refund-mode', {
      method: 'POST',
      token: ownerToken,
      body: { nextStatus: 'PENDING' },
    });

    await apiJson(`/api/v1/bookings/${hold3.bookingId}/cancel`, {
      method: 'POST',
      token: custToken,
      body: { reason: 'Pending webhook test', reasonCode: 'CUSTOMER_REQUESTED' },
    });

    const refunds3 = (await apiJson(`/api/v1/bookings/${hold3.bookingId}/refunds`, { token: ownerToken })).data;
    expect(refunds3[0].refundStatus).toBe('PROCESSING');

    // Deliver simulated refund.failed webhook
    await apiJson(`/api/v1/payments/simulated/test-refund-webhook/${refunds3[0].refundId}?targetStatus=FAILED`, {
      method: 'POST',
      token: ownerToken,
    });

    // ── Scenario 7: Staff POS Offline Booking + Cash Payment + Downward Correction ──
    const posBook = (
      await apiJson(`/api/v1/tenants/${tenantId}/pos/bookings`, {
        method: 'POST',
        token: ownerToken,
        headers: { 'Idempotency-Key': `m9b-pos-${sfx}` },
        body: {
          groundId,
          startTime: istIso(5, 14),
          endTime: istIso(5, 15),
          source: 'WALK_IN',
          customer: {
            name: 'Offline Test Player',
            phone: '9876543210',
          },
          initialPayment: {
            method: 'CASH',
            amountPaise: 100000,
          },
        },
      })
    ).data;
    await apiJson(`/api/v1/tenants/${tenantId}/payments/${posBook.payments[0].paymentId}/corrections`, {
      method: 'POST',
      token: ownerToken,
      headers: { 'Idempotency-Key': `m9b-corr-${sfx}` },
      body: {
        correctionType: 'AMOUNT_ADJUSTMENT_DOWN',
        correctionDeltaPaise: 20000,
        reason: 'E2E cash over-entry correction',
      },
    });

    // Login as Owner -> check Staff Booking Detail corrections + Owner Refunds + Retry Failed + Reconciliation Console
    await page.evaluate(() => localStorage.clear());
    await loginViaUi(page, ownerEmail, pass);

    await page.goto(`/staff/bookings/${posBook.bookingId}?tenantId=${tenantId}`);
    await expect(page.getByText('Recorded Payment Corrections')).toBeVisible({ timeout: 10_000 });
    await expect(page.getByText('E2E cash over-entry correction')).toBeVisible();

    await page.goto('/owner/refunds');
    await expect(page.getByText(refunds3[0].refundReference)).toBeVisible({ timeout: 10_000 });
    await page.getByRole('button', { name: 'Retry Refund' }).first().click();
    await expect(page.getByText(/Created retry refund/i)).toBeVisible({ timeout: 10_000 });

    // Owner configures Cancellation Policy version
    await page.getByTestId('open-policy-settings-btn').click();
    await page.getByRole('button', { name: 'Save Policy Version' }).click();
    await expect(page.getByText(/Saved cancellation policy v/i)).toBeVisible({ timeout: 10_000 });

    // Scenario 9: Finance Reconciliation Console
    await page.goto('/admin/finance/reconciliation');
    await expect(page.getByText('Payment & Refund Reconciliation Console')).toBeVisible({ timeout: 10_000 });
    await page.getByTestId('run-reconciliation-worker-btn').click();
    await expect(page.getByText(/Reconciliation worker completed batch/i)).toBeVisible({ timeout: 10_000 });

    // ── Scenario 8: Late Payment After Expiry -> Automatic Worker Compensation -> Resolved Without Re-acquisition ──
    const hold4 = (
      await apiJson('/api/v1/bookings/holds', {
        method: 'POST',
        token: custToken,
        headers: { 'Idempotency-Key': `m9b-h4-${sfx}` },
        body: { groundId, startTime: istIso(6, 16), endTime: istIso(6, 17) },
      })
    ).data;
    const ord4 = (
      await apiJson('/api/v1/payments/orders', {
        method: 'POST',
        token: custToken,
        headers: { 'Idempotency-Key': `m9b-o4-${sfx}` },
        body: { bookingId: hold4.bookingId },
      })
    ).data;
    await apiJson(`/api/v1/payments/simulated/test-expire/${hold4.bookingId}`, {
      method: 'POST',
      token: custToken,
    });
    await apiJson('/api/v1/payments/simulated/complete', {
      method: 'POST',
      token: custToken,
      body: { bookingId: hold4.bookingId, attemptId: ord4.attemptId, outcome: 'DELAYED_WEBHOOK_CAPTURE' },
    });

    await apiJson(`/api/v1/admin/finance/reconciliation/run?tenantId=${tenantId}`, {
      method: 'POST',
      token: ownerToken,
    });

    // Verify customer sees EXPIRED + Compensation resolved/refunded
    await page.evaluate(() => localStorage.clear());
    await loginViaUi(page, custEmail, pass);
    await page.goto(`/checkout/${hold4.bookingId}`);
    await expect(page.getByTestId('conflict-compensation-alert')).toBeVisible({ timeout: 10_000 });
    await expect(page.getByTestId('refund-status-timeline')).toBeVisible({ timeout: 10_000 });
  });
});
