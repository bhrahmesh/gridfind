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

test.describe('Milestone 9A Simulated Checkout & Recovery E2E', () => {
  test('simulated success, failure retry, interrupted reload recovery, delayed webhook poll, and late capture compensation', async ({
    page,
  }) => {
    // Seed owner + customer + venue + ground + operating hours + pricing
    const sfx = Date.now().toString(36);
    const pass = 'TestPass@123';
    const ownerEmail = `pay-own-${sfx}@grydfynd.in`;
    const custEmail = `pay-cust-${sfx}@grydfynd.in`;

    expect(
      (await apiJson('/api/v1/auth/register', { method: 'POST', body: { fullName: 'Pay Owner', email: ownerEmail, password: pass } })).status
    ).toBe(201);
    expect(
      (await apiJson('/api/v1/auth/register', { method: 'POST', body: { fullName: 'Checkout Customer', email: custEmail, password: pass } })).status
    ).toBe(201);

    const ownerToken = (await apiJson('/api/v1/auth/login', { method: 'POST', body: { email: ownerEmail, password: pass } })).data.accessToken as string;
    const custToken = (await apiJson('/api/v1/auth/login', { method: 'POST', body: { email: custEmail, password: pass } })).data.accessToken as string;

    const gwCfg = await apiJson('/api/v1/payments/config', { token: custToken });
    expect(gwCfg.status).toBe(200);
    expect(gwCfg.data.mode).toBe('SIMULATED_DEV');
    expect(gwCfg.data.simulated).toBe(true);

    const tenantRes = await apiJson('/api/v1/tenants', {
      method: 'POST',
      token: ownerToken,
      body: { businessName: `Pay Turf ${sfx}`, city: 'Bengaluru', state: 'Karnataka' },
    });
    const tenantId = tenantRes.data.id as string;

    const venueRes = await apiJson(`/api/v1/tenants/${tenantId}/venues`, {
      method: 'POST',
      token: ownerToken,
      body: {
        name: `Pay Arena ${sfx}`,
        addressLine1: '12 MG Road',
        city: 'Bengaluru',
        state: 'Karnataka',
        postalCode: '560001',
      },
    });
    const venueId = venueRes.data.id as string;

    const sports = (await apiJson('/api/v1/sports')).data as Array<{ id: string; code: string }>;
    const footballId = sports.find((s) => s.code === 'FOOTBALL')!.id;

    const gRes = await apiJson(`/api/v1/venues/${venueId}/grounds`, {
      method: 'POST',
      token: ownerToken,
      body: { name: 'Checkout Pitch 1', sportId: footballId, groundType: 'OUTDOOR', surfaceType: 'FIFA Turf', capacity: 12 },
    });
    const groundId = gRes.data.id as string;

    await apiJson(`/api/v1/venues/${venueId}/operating-hours`, {
      method: 'POST',
      token: ownerToken,
      body: {
        schedule: [1, 2, 3, 4, 5, 6, 7].map((d) => ({
          dayOfWeek: d,
          openTime: '06:00',
          closeTime: '23:00',
          closed: false,
        })),
      },
    });

    await apiJson(`/api/v1/grounds/${groundId}/pricing-rules`, {
      method: 'POST',
      token: ownerToken,
      body: {
        ruleName: 'Standard ₹1,200',
        ruleType: 'REGULAR',
        startTime: '06:00',
        endTime: '23:00',
        pricePaise: 120000,
        priority: 0,
      },
    });

    const createCustomerHold = async (hour: number): Promise<string> => {
      const h = await apiJson('/api/v1/bookings/holds', {
        method: 'POST',
        token: custToken,
        headers: { 'Idempotency-Key': `hold-${sfx}-${hour}` },
        body: {
          groundId,
          startTime: istIso(3, hour, 0),
          endTime: istIso(3, hour + 1, 0),
        },
      });
      expect(h.status).toBe(201);
      return h.data.bookingId as string;
    };

    await loginViaUi(page, custEmail, pass);

    // ── 1. Simulated Successful Checkout ──
    const b1 = await createCustomerHold(8);
    await page.goto(`/checkout/${b1}`);
    await expect(page.getByTestId('simulated-gateway-banner')).toBeVisible();
    await page.getByRole('button', { name: /open simulated checkout/i }).click();
    await expect(page.getByTestId('simulated-checkout-modal')).toBeVisible();
    await page.getByRole('button', { name: /simulate payment success \(captured\)/i }).click();
    await expect(page.getByTestId('booking-confirmed-card')).toBeVisible();
    await expect(page.getByTestId('booking-confirmed-card')).toContainText('SIMULATED_DEV');

    // ── 2. Failed Checkout + Retry Success ──
    const b2 = await createCustomerHold(10);
    await page.goto(`/checkout/${b2}`);
    await page.getByRole('button', { name: /open simulated checkout/i }).click();
    await page.getByRole('button', { name: /simulate payment failure/i }).click();
    await expect(page.getByText(/card declined by issuer/i).first()).toBeVisible();
    await page.getByRole('button', { name: /retry payment/i }).click();
    await expect(page.getByTestId('simulated-checkout-modal')).toBeVisible();
    await page.getByRole('button', { name: /simulate payment success \(captured\)/i }).click();
    await expect(page.getByTestId('booking-confirmed-card')).toBeVisible();

    // ── 3. Interrupted Checkout + Page Reload Recovery ──
    const b3 = await createCustomerHold(12);
    await page.goto(`/checkout/${b3}`);
    await page.getByRole('button', { name: /open simulated checkout/i }).click();
    await expect(page.getByTestId('simulated-checkout-modal')).toBeVisible();
    await page.getByRole('button', { name: /interrupt \/ close checkout/i }).click();
    await expect(page.getByTestId('simulated-checkout-modal')).toHaveCount(0);

    await page.reload();
    await expect(page.getByTestId('payment-attempt-status-card')).toContainText('Attempt #1 (ORDER_CREATED)');
    await page.getByRole('button', { name: /resume checkout/i }).click();
    await expect(page.getByTestId('simulated-checkout-modal')).toBeVisible();
    await page.getByRole('button', { name: /simulate payment success \(captured\)/i }).click();
    await expect(page.getByTestId('booking-confirmed-card')).toBeVisible();

    // ── 4. Delayed Webhook Confirmation (Authorized -> Auto-Poll Confirms) ──
    const b4 = await createCustomerHold(14);
    await page.goto(`/checkout/${b4}`);
    await page.getByRole('button', { name: /open simulated checkout/i }).click();
    await page.getByRole('button', { name: /simulate authorized/i }).click();
    await expect(page.getByTestId('payment-attempt-status-card')).toContainText('AUTHORIZED');

    const b4Status = await apiJson(`/api/v1/payments/bookings/${b4}`, { token: custToken });
    const attempt4Id = b4Status.data.latestAttempt.attemptId as string;
    const delayedRes = await apiJson('/api/v1/payments/simulated/complete', {
      method: 'POST',
      token: custToken,
      body: { bookingId: b4, attemptId: attempt4Id, outcome: 'DELAYED_WEBHOOK_CAPTURE' },
    });
    expect(delayedRes.status).toBe(200);
    await expect(page.getByTestId('booking-confirmed-card')).toBeVisible({ timeout: 15_000 });

    // ── 5. Expired Reservation With Late Captured Payment Compensation ──
    const b5 = await createCustomerHold(16);
    const ord5 = await apiJson('/api/v1/payments/orders', {
      method: 'POST',
      token: custToken,
      headers: { 'Idempotency-Key': `exp-ord-${sfx}` },
      body: { bookingId: b5 },
    });
    expect(ord5.status).toBe(201);
    const attempt5Id = ord5.data.attemptId as string;

    const exp5 = await apiJson(`/api/v1/payments/simulated/test-expire/${b5}`, {
      method: 'POST',
      token: custToken,
    });
    expect(exp5.status).toBe(200);
    expect(exp5.data.bookingStatus).toBe('EXPIRED');

    const lateWebhookRes = await apiJson('/api/v1/payments/simulated/complete', {
      method: 'POST',
      token: custToken,
      body: { bookingId: b5, attemptId: attempt5Id, outcome: 'DELAYED_WEBHOOK_CAPTURE' },
    });
    expect(lateWebhookRes.status).toBe(200);

    await page.goto(`/checkout/${b5}`);
    await expect(page.getByText('Expired', { exact: true })).toBeVisible();
    await expect(page.getByTestId('conflict-compensation-alert')).toBeVisible();
    await expect(page.getByTestId('conflict-compensation-alert')).toContainText('LATE_CAPTURE_AFTER_EXPIRY');
    await expect(page.getByTestId('conflict-compensation-alert')).toContainText('REQUIRED');
  });
});
