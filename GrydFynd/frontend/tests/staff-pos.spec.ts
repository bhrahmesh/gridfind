import { test, expect, Browser, Page } from '@playwright/test';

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

function istDateStr(daysAhead: number): string {
  return istIso(daysAhead, 0, 0).slice(0, 10);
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

test.describe('Milestone 8 Staff POS & Multi-Channel E2E', () => {
  test('walk-in guest receipt, pay-later, partial->full UPI balance, multi-channel conflict, maintenance, isolation & live sync', async ({
    browser,
  }: {
    browser: Browser;
  }) => {
    const sfx = Date.now().toString(36);
    const pass = 'TestPass@123';
    const ownerEmail = `pos-own-${sfx}@grydfynd.in`;
    const staffEmail = `pos-stf-${sfx}@grydfynd.in`;
    const tenantBStaffEmail = `pos-stb-${sfx}@grydfynd.in`;
    const custEmail = `pos-cust-${sfx}@grydfynd.in`;

    // Seed users, tenants A & B, venue, ground, operating hours, pricing
    expect((await apiJson('/api/v1/auth/register', { method: 'POST', body: { fullName: 'POS Owner', email: ownerEmail, password: pass } })).status).toBe(201);
    expect((await apiJson('/api/v1/auth/register', { method: 'POST', body: { fullName: 'POS Staff', email: staffEmail, password: pass } })).status).toBe(201);
    expect((await apiJson('/api/v1/auth/register', { method: 'POST', body: { fullName: 'Tenant B Owner', email: tenantBStaffEmail, password: pass } })).status).toBe(201);
    expect((await apiJson('/api/v1/auth/register', { method: 'POST', body: { fullName: 'Marketplace Player', email: custEmail, password: pass } })).status).toBe(201);

    const ownerToken = (await apiJson('/api/v1/auth/login', { method: 'POST', body: { email: ownerEmail, password: pass } })).data.accessToken as string;
    const staffToken = (await apiJson('/api/v1/auth/login', { method: 'POST', body: { email: staffEmail, password: pass } })).data.accessToken as string;
    const tenantBToken = (await apiJson('/api/v1/auth/login', { method: 'POST', body: { email: tenantBStaffEmail, password: pass } })).data.accessToken as string;
    const custToken = (await apiJson('/api/v1/auth/login', { method: 'POST', body: { email: custEmail, password: pass } })).data.accessToken as string;

    const tenantARes = await apiJson('/api/v1/tenants', {
      method: 'POST',
      token: ownerToken,
      body: { businessName: `POS Turf A ${sfx}`, city: 'Bengaluru', state: 'Karnataka' },
    });
    const tenantAId = tenantARes.data.id as string;

    const tenantBRes = await apiJson('/api/v1/tenants', {
      method: 'POST',
      token: tenantBToken,
      body: { businessName: `POS Turf B ${sfx}`, city: 'Mumbai', state: 'Maharashtra' },
    });
    const tenantBId = tenantBRes.data.id as string;

    // Authorize POS Staff with offline payment permission
    const addStaffRes = await apiJson(`/api/v1/tenants/${tenantAId}/members`, {
      method: 'POST',
      token: ownerToken,
      body: { email: staffEmail, role: 'GROUND_STAFF', canCollectOfflinePayments: true },
    });
    expect(addStaffRes.status).toBe(201);

    const venueRes = await apiJson(`/api/v1/tenants/${tenantAId}/venues`, {
      method: 'POST',
      token: ownerToken,
      body: {
        name: `POS Venue ${sfx}`,
        addressLine1: '100 Ft Rd',
        city: 'Bengaluru',
        state: 'Karnataka',
        postalCode: '560038',
      },
    });
    const venueId = venueRes.data.id as string;
    const sports = (await apiJson('/api/v1/sports')).data as Array<{ id: string; code: string }>;
    const footballId = sports.find((s) => s.code === 'FOOTBALL')!.id;

    const g1Res = await apiJson(`/api/v1/venues/${venueId}/grounds`, {
      method: 'POST',
      token: ownerToken,
      body: { name: 'Main Turf', sportId: footballId, groundType: 'OUTDOOR', surfaceType: 'FIFA Turf', capacity: 14 },
    });
    const groundId = g1Res.data.id as string;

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
        ruleName: 'Standard Rate',
        ruleType: 'REGULAR',
        startTime: '06:00',
        endTime: '22:00',
        pricePaise: 100000,
        priority: 0,
      },
    });

    // Maintenance block 15:00-16:00 IST on targetDay
    const targetDay = istDateStr(2);
    const maintRes = await apiJson(`/api/v1/grounds/${groundId}/maintenance-blocks`, {
      method: 'POST',
      token: ownerToken,
      body: { startTime: istIso(2, 15, 0), endTime: istIso(2, 16, 0), reason: 'Net repair' },
    });
    expect(maintRes.status).toBe(201);

    // Open Owner Calendar context + Staff POS context in Chrome
    const ownerCtx = await browser.newContext();
    const staffCtx = await browser.newContext();
    const ownerPage = await ownerCtx.newPage();
    const staffPage = await staffCtx.newPage();

    await loginViaUi(ownerPage, ownerEmail, pass);
    await ownerPage.goto('/owner/calendar');
    await expect(ownerPage.getByText('Live Sync')).toBeVisible({ timeout: 15_000 });
    await ownerPage.getByLabel('Jump to date').fill(targetDay);

    await loginViaUi(staffPage, staffEmail, pass);
    await staffPage.goto('/staff/pos');
    await expect(staffPage.getByText('Multi-Channel Assisted Booking')).toBeVisible();
    await expect(staffPage.locator('#pos-ground option')).toHaveCount(1);
    await staffPage.getByLabel('Booking Date').fill(targetDay);

    // SCENARIO 5: Maintenance slot 03:00 pm – 04:00 pm is disabled in POS; direct API attempt returns 409
    const maintSlotBtn = staffPage.locator('button', { hasText: /^03:00 pm/i });
    await expect(maintSlotBtn).toBeDisabled();
    const overlapMaintPos = await apiJson(`/api/v1/tenants/${tenantAId}/pos/bookings`, {
      method: 'POST',
      token: staffToken,
      headers: { 'Idempotency-Key': `e2e-maint-${sfx}` },
      body: {
        groundId,
        startTime: istIso(2, 15, 0),
        endTime: istIso(2, 16, 0),
        source: 'WALK_IN',
        customer: { customerId: null, name: 'Blocked Guest', phone: '9111122222' },
      },
    });
    expect(overlapMaintPos.status).toBe(409);

    // SCENARIO 6: Tenant isolation (Tenant B cannot read/book Tenant A POS)
    const crossTenantGet = await apiJson(`/api/v1/tenants/${tenantAId}/pos/bookings`, { token: tenantBToken });
    expect(crossTenantGet.status).toBe(403);
    const crossTenantPost = await apiJson(`/api/v1/tenants/${tenantAId}/pos/bookings`, {
      method: 'POST',
      token: tenantBToken,
      headers: { 'Idempotency-Key': `e2e-xt-${sfx}` },
      body: {
        groundId,
        startTime: istIso(2, 9, 0),
        endTime: istIso(2, 10, 0),
        source: 'WALK_IN',
        customer: { customerId: null, name: 'Cross Guest', phone: '9111122222' },
      },
    });
    expect(crossTenantPost.status).toBe(403);

    // SCENARIO 1 & 7: Staff creates Walk-In guest booking with Cash payment -> Printable Acknowledgement -> Owner calendar syncs live
    await staffPage.locator('button', { hasText: /^09:00 am/i }).click();
    await staffPage.getByLabel(/Customer Name/i).fill('Arjun Walkin');
    await staffPage.getByLabel(/Phone Number/i).fill('9876543210');
    await staffPage.getByRole('button', { name: 'Confirm Booking' }).click();

    await expect(staffPage.getByText(/GrydFynd Booking Acknowledgement/i)).toBeVisible();
    await expect(staffPage.getByTestId('receipt-payment-status')).toHaveText('PAID');
    const receiptRefText = await staffPage.locator('h2').filter({ hasText: /^GF-/ }).textContent();
    const walkInRef = receiptRefText?.trim() || '';
    expect(walkInRef).toMatch(/^GF-/);

    // Real-time update on Owner Calendar + Customer availability shows slot UNAVAILABLE
    await expect(ownerPage.locator('button', { hasText: `Booking ${walkInRef}` })).toBeVisible({ timeout: 15_000 });
    const custAvailRes = await apiJson(`/api/v1/grounds/${groundId}/availability?date=${targetDay}`, { token: custToken });
    const slot9am = (custAvailRes.data.slots as Array<{ startTime: string; status: string }>).find((s) =>
      s.startTime.startsWith(istIso(2, 9, 0).slice(0, 13)) || new Date(s.startTime).getTime() === new Date(istIso(2, 9, 0)).getTime()
    );
    expect(slot9am?.status).toBe('UNAVAILABLE');

    // SCENARIO 2: Phone booking with Pay Later -> CONFIRMED & UNPAID
    await staffPage.getByRole('button', { name: '+ New POS Booking' }).click();
    await staffPage.getByRole('button', { name: 'Phone', exact: true }).click();
    await staffPage.locator('button', { hasText: /^10:00 am/i }).click();
    await staffPage.getByLabel(/Customer Name/i).fill('Ravi Caller');
    await staffPage.getByLabel(/Phone Number/i).fill('9876501122');
    await staffPage.getByRole('button', { name: 'Pay Later (Unpaid)' }).click();
    await staffPage.getByRole('button', { name: 'Confirm Booking' }).click();

    await expect(staffPage.getByTestId('receipt-payment-status')).toHaveText('UNPAID');
    await expect(staffPage.getByText('₹1,000').first()).toBeVisible();

    // SCENARIO 3 & 8 & 9: Partial payment -> Navigate to detail -> Subsequent Offline UPI -> Network failure retry & duplicate click safety
    await staffPage.getByRole('button', { name: '+ New POS Booking' }).click();
    await staffPage.locator('button', { hasText: /^11:00 am/i }).click();
    await staffPage.getByLabel(/Customer Name/i).fill('Kiran Partial');
    await staffPage.getByLabel(/Phone Number/i).fill('9900011223');
    await staffPage.getByRole('button', { name: 'Half' }).click(); // ₹500 out of ₹1,000

    // Simulate transient network failure once on POST /pos/bookings -> no fake success -> restore -> safe retry creates 1 booking!
    let failedOnce = false;
    await staffPage.route(`**/api/v1/tenants/${tenantAId}/pos/bookings`, async (route) => {
      if (route.request().method() === 'POST' && !failedOnce) {
        failedOnce = true;
        await route.abort('failed');
        return;
      }
      await route.continue();
    });

    await staffPage.getByRole('button', { name: 'Confirm Booking' }).click();
    await expect(staffPage.getByRole('alert').filter({ hasText: /unreachable|failed|retry/i })).toBeVisible();
    await expect(staffPage.getByText(/GrydFynd Booking Acknowledgement/i)).not.toBeVisible();

    // Retry with preserved idempotency key after network restoration
    await staffPage.getByRole('button', { name: 'Confirm Booking' }).click();
    await expect(staffPage.getByTestId('receipt-payment-status')).toHaveText('PARTIALLY_PAID');
    const partialRef = (await staffPage.locator('h2').filter({ hasText: /^GF-/ }).textContent())?.trim() || '';

    // Locate booking in history and record remaining ₹500 via UPI_OFFLINE
    await staffPage.goto('/staff/bookings');
    await expect(staffPage.getByText(partialRef)).toBeVisible();
    await staffPage.locator('tr', { hasText: partialRef }).getByRole('link', { name: /Inspect/i }).click();
    await expect(staffPage.getByTestId('receipt-payment-status')).toHaveText('PARTIALLY_PAID');
    await staffPage.locator('select').selectOption('UPI_OFFLINE');
    await staffPage.getByPlaceholder('UTR / Txn Ref').fill(`UTR-${sfx}`);
    await staffPage.getByRole('button', { name: 'Record Offline Payment' }).click();
    await expect(staffPage.getByTestId('receipt-payment-status')).toHaveText('PAID');

    // SCENARIO 4: Customer marketplace holds 12:00 PM slot while POS has 12:00 PM open -> POS submit returns 409 preserving customer inputs & refreshes
    await staffPage.goto('/staff/pos');
    await expect(staffPage.locator('#pos-ground option')).toHaveCount(1);
    await staffPage.getByLabel('Booking Date').fill(targetDay);
    await expect(staffPage.locator('button', { hasText: /^03:00 pm/i })).toBeDisabled();
    await staffPage.locator('button', { hasText: /^12:00 pm/i }).click();
    await staffPage.getByLabel(/Customer Name/i).fill('Conflict Survivor');
    await staffPage.getByLabel(/Phone Number/i).fill('9812345678');

    const custHoldRes = await apiJson('/api/v1/bookings/holds', {
      method: 'POST',
      token: custToken,
      headers: { 'Idempotency-Key': `e2e-race-${sfx}` },
      body: { groundId, startTime: istIso(2, 12, 0), endTime: istIso(2, 13, 0) },
    });
    expect(custHoldRes.status).toBe(201);

    await staffPage.getByRole('button', { name: 'Confirm Booking' }).click();
    await expect(staffPage.getByRole('alert').filter({ hasText: /longer available|conflict|already/i })).toBeVisible();
    await expect(staffPage.getByLabel(/Customer Name/i)).toHaveValue('Conflict Survivor');
    await expect(staffPage.locator('button', { hasText: /^12:00 pm/i })).toBeDisabled();

    await ownerCtx.close();
    await staffCtx.close();
  });
});
