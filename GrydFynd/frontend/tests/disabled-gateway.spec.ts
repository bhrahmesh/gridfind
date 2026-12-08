import { test, expect, Page } from '@playwright/test';

const API_BASE = process.env.E2E_API_BASE_URL || 'http://localhost:8081';

function istIso(daysAhead: number, hour: number): string {
  const now = new Date();
  const istNow = new Date(now.getTime() + 330 * 60_000);
  const target = new Date(
    Date.UTC(istNow.getUTCFullYear(), istNow.getUTCMonth(), istNow.getUTCDate() + daysAhead)
  );
  const y = target.getUTCFullYear();
  const m = String(target.getUTCMonth() + 1).padStart(2, '0');
  const d = String(target.getUTCDate()).padStart(2, '0');
  return `${y}-${m}-${d}T${String(hour).padStart(2, '0')}:00:00+05:30`;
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

test.describe('Milestone 9A Disabled Gateway UI', () => {
  test('disabled gateway shows clear unavailable UI with zero false confirmation button', async ({
    page,
  }) => {
    const sfx = Date.now().toString(36);
    const pass = 'TestPass@123';
    const ownerEmail = `dis-own-${sfx}@grydfynd.in`;
    const custEmail = `dis-cust-${sfx}@grydfynd.in`;

    expect(
      (await apiJson('/api/v1/auth/register', { method: 'POST', body: { fullName: 'Dis Owner', email: ownerEmail, password: pass } })).status
    ).toBe(201);
    expect(
      (await apiJson('/api/v1/auth/register', { method: 'POST', body: { fullName: 'Dis Player', email: custEmail, password: pass } })).status
    ).toBe(201);

    const ownerToken = (await apiJson('/api/v1/auth/login', { method: 'POST', body: { email: ownerEmail, password: pass } })).data.accessToken as string;
    const custToken = (await apiJson('/api/v1/auth/login', { method: 'POST', body: { email: custEmail, password: pass } })).data.accessToken as string;

    const cfg = await apiJson('/api/v1/payments/config', { token: custToken });
    expect(cfg.status).toBe(200);
    expect(cfg.data.mode).toBe('DISABLED');
    expect(cfg.data.onlinePaymentAvailable).toBe(false);

    const tenantRes = await apiJson('/api/v1/tenants', {
      method: 'POST',
      token: ownerToken,
      body: { businessName: `Dis Turf ${sfx}`, city: 'Pune', state: 'Maharashtra' },
    });
    const tenantId = tenantRes.data.id as string;

    const venueRes = await apiJson(`/api/v1/tenants/${tenantId}/venues`, {
      method: 'POST',
      token: ownerToken,
      body: {
        name: `Dis Arena ${sfx}`,
        addressLine1: '5 FC Road',
        city: 'Pune',
        state: 'Maharashtra',
        postalCode: '411004',
      },
    });
    const venueId = venueRes.data.id as string;

    const sports = (await apiJson('/api/v1/sports')).data as Array<{ id: string; code: string }>;
    const footballId = sports.find((s) => s.code === 'FOOTBALL')!.id;

    const gRes = await apiJson(`/api/v1/venues/${venueId}/grounds`, {
      method: 'POST',
      token: ownerToken,
      body: { name: 'Dis Court 1', sportId: footballId, groundType: 'OUTDOOR', surfaceType: 'Turf', capacity: 10 },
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
        ruleName: 'Standard ₹1,000',
        ruleType: 'REGULAR',
        startTime: '06:00',
        endTime: '23:00',
        pricePaise: 100000,
        priority: 0,
      },
    });

    const holdRes = await apiJson('/api/v1/bookings/holds', {
      method: 'POST',
      token: custToken,
      headers: { 'Idempotency-Key': `dis-hold-${sfx}` },
      body: { groundId, startTime: istIso(4, 11), endTime: istIso(4, 12) },
    });
    expect(holdRes.status).toBe(201);
    const bookingId = holdRes.data.bookingId as string;

    await loginViaUi(page, custEmail, pass);
    await page.goto(`/checkout/${bookingId}`);

    await expect(page.getByTestId('gateway-disabled-banner')).toBeVisible();
    await expect(page.getByTestId('gateway-disabled-banner')).toContainText(/Online Payments Temporarily Unavailable/i);
    await expect(page.getByRole('button', { name: /pay now|confirm booking|open simulated checkout/i })).toHaveCount(0);
    await expect(page.getByTestId('booking-confirmed-card')).toHaveCount(0);
  });
});
