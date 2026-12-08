import { test, expect, Browser, BrowserContext, Page } from '@playwright/test';
import {
  BoundedEventDeduplicator,
  isNotificationRelevant,
  parseAndValidateNotification,
} from '../src/lib/realtime/calendarRealtime';
import type { CalendarChangeNotification } from '../src/types/realtime';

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

test.describe('Realtime Calendar Relevance & Deduplication Logic', () => {
  test('validates payloads, deduplicates eventIds, and filters by tenant/venue/range/previousInterval', () => {
    const validRaw = JSON.stringify({
      schemaVersion: 1,
      eventId: 'evt-1',
      type: 'MAINTENANCE_UPDATED',
      tenantId: 't1',
      venueId: 'v1',
      groundId: 'g1',
      reservationId: 'r1',
      affectedFrom: '2026-12-05T10:00:00Z',
      affectedTo: '2026-12-05T11:00:00Z',
      previousFrom: '2026-12-04T10:00:00Z',
      previousTo: '2026-12-04T11:00:00Z',
      fullVenueInvalidation: false,
      occurredAt: '2026-12-01T09:00:00Z',
    });

    const parsed = parseAndValidateNotification(validRaw);
    expect(parsed).not.toBeNull();
    expect(parseAndValidateNotification('{"bad":true}')).toBeNull();

    const dedup = new BoundedEventDeduplicator();
    expect(dedup.hasSeen('evt-1')).toBe(false);
    expect(dedup.hasSeen('evt-1')).toBe(true);

    const scopeDay4 = {
      tenantId: 't1',
      venueId: 'v1',
      rangeFromIso: '2026-12-04T00:00:00Z',
      rangeToIso: '2026-12-05T00:00:00Z',
      selectedGroundIds: [],
    };
    // Maintenance moved from Dec 4 to Dec 5: MUST still trigger Dec 4 refresh via previousFrom/To!
    expect(isNotificationRelevant(parsed!, scopeDay4)).toBe(true);

    // Unrelated venue or out-of-range ignored
    expect(isNotificationRelevant(parsed!, { ...scopeDay4, venueId: 'v2' })).toBe(false);
    expect(
      isNotificationRelevant(parsed!, {
        ...scopeDay4,
        rangeFromIso: '2026-12-01T00:00:00Z',
        rangeToIso: '2026-12-02T00:00:00Z',
      })
    ).toBe(false);

    // Full venue invalidation always refreshes matching tenant+venue
    const configEvt: CalendarChangeNotification = {
      ...parsed!,
      type: 'VENUE_CONFIG_UPDATED',
      affectedFrom: null,
      affectedTo: null,
      previousFrom: null,
      previousTo: null,
      fullVenueInvalidation: true,
    };
    expect(isNotificationRelevant(configEvt, scopeDay4)).toBe(true);
  });
});

test.describe('Multi-Session Real-Time WebSocket Calendar E2E', () => {
  test('syncs customer bookings, maintenance lifecycle, owner cancellation, offline recovery, views & membership revocation', async ({
    browser,
  }: {
    browser: Browser;
  }) => {
    const sfx = Date.now().toString(36);
    const pass = 'TestPass@123';
    const ownerEmail = `e2e-own-${sfx}@grydfynd.in`;
    const mgrEmail = `e2e-mgr-${sfx}@grydfynd.in`;
    const custEmail = `e2e-cust-${sfx}@grydfynd.in`;

    // Seed isolated E2E fixture via API
    expect((await apiJson('/api/v1/auth/register', { method: 'POST', body: { fullName: 'E2E Owner', email: ownerEmail, password: pass } })).status).toBe(201);
    expect((await apiJson('/api/v1/auth/register', { method: 'POST', body: { fullName: 'E2E Manager', email: mgrEmail, password: pass } })).status).toBe(201);
    expect((await apiJson('/api/v1/auth/register', { method: 'POST', body: { fullName: 'E2E Customer', email: custEmail, password: pass } })).status).toBe(201);

    const ownerLogin = await apiJson('/api/v1/auth/login', { method: 'POST', body: { email: ownerEmail, password: pass } });
    const ownerToken = ownerLogin.data.accessToken as string;
    const mgrLogin = await apiJson('/api/v1/auth/login', { method: 'POST', body: { email: mgrEmail, password: pass } });
    const mgrToken = mgrLogin.data.accessToken as string;
    const custLogin = await apiJson('/api/v1/auth/login', { method: 'POST', body: { email: custEmail, password: pass } });
    const custToken = custLogin.data.accessToken as string;

    const tenantRes = await apiJson('/api/v1/tenants', {
      method: 'POST',
      token: ownerToken,
      body: { businessName: `Live Arena ${sfx}`, city: 'Bengaluru', state: 'Karnataka' },
    });
    const tenantId = tenantRes.data.id as string;

    const addMgrRes = await apiJson(`/api/v1/tenants/${tenantId}/members`, {
      method: 'POST',
      token: ownerToken,
      body: { email: mgrEmail, role: 'VENUE_MANAGER' },
    });
    expect(addMgrRes.status).toBe(201);
    const managerUserId = addMgrRes.data.userId as string;

    const venueRes = await apiJson(`/api/v1/tenants/${tenantId}/venues`, {
      method: 'POST',
      token: ownerToken,
      body: {
        name: `Realtime Turf ${sfx}`,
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
      body: { name: 'Court A', sportId: footballId, groundType: 'OUTDOOR', surfaceType: 'FIFA Turf', capacity: 14 },
    });
    const ground1Id = g1Res.data.id as string;

    await apiJson(`/api/v1/venues/${venueId}/grounds`, {
      method: 'POST',
      token: ownerToken,
      body: { name: 'Court B', sportId: footballId, groundType: 'COVERED', surfaceType: 'Turf', capacity: 10 },
    });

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

    await apiJson(`/api/v1/grounds/${ground1Id}/pricing-rules`, {
      method: 'POST',
      token: ownerToken,
      body: {
        ruleName: 'Standard',
        ruleType: 'REGULAR',
        startTime: '06:00',
        endTime: '23:00',
        pricePaise: 120000,
        priority: 0,
      },
    });

    const targetDateStr = istDateStr(2);

    // Open two separate isolated browser sessions: Context A (Owner) & Context B (Manager)
    const ownerCtx: BrowserContext = await browser.newContext();
    const mgrCtx: BrowserContext = await browser.newContext();
    const ownerPage = await ownerCtx.newPage();
    const mgrPage = await mgrCtx.newPage();

    let ownerWsCount = 0;
    ownerPage.on('websocket', (ws) => {
      if (ws.url().includes('/ws')) ownerWsCount += 1;
    });

    await loginViaUi(ownerPage, ownerEmail, pass);
    await loginViaUi(mgrPage, mgrEmail, pass);

    await ownerPage.goto('/owner/calendar');
    await mgrPage.goto('/owner/calendar');

    // Both reach Live Sync and establish 1 controlled WebSocket connection
    await expect(ownerPage.getByText('Live Sync')).toBeVisible();
    await expect(mgrPage.getByText('Live Sync')).toBeVisible();
    expect(ownerWsCount).toBe(1);

    // Navigate both calendars to targetDateStr
    await ownerPage.getByLabel('Jump to date').fill(targetDateStr);
    await mgrPage.getByLabel('Jump to date').fill(targetDateStr);
    await expect(ownerPage.getByText('Court A', { exact: true })).toBeVisible();
    await expect(ownerPage.getByText('Court B', { exact: true })).toBeVisible();

    // SCENARIO 1: Customer creates & confirms booking -> BOTH Owner & Manager update automatically
    const holdRes = await apiJson('/api/v1/bookings/holds', {
      method: 'POST',
      token: custToken,
      headers: { 'Idempotency-Key': `e2e-hold-${sfx}` },
      body: { groundId: ground1Id, startTime: istIso(2, 10, 0), endTime: istIso(2, 11, 0) },
    });
    expect(holdRes.status).toBe(201);
    const bookingId = holdRes.data.bookingId as string;
    const bookingRef = holdRes.data.bookingReference as string;

    await expect(ownerPage.locator('button', { hasText: `Booking ${bookingRef}` })).toBeVisible();
    await expect(mgrPage.locator('button', { hasText: `Booking ${bookingRef}` })).toBeVisible();

    const ordRes = await apiJson('/api/v1/payments/orders', {
      method: 'POST',
      token: custToken,
      headers: { 'Idempotency-Key': `e2e-ord-${sfx}` },
      body: { bookingId },
    });
    expect(ordRes.ok).toBeTruthy();
    const simRes = await apiJson('/api/v1/payments/simulated/complete', {
      method: 'POST',
      token: custToken,
      body: { bookingId, attemptId: ordRes.data.attemptId, outcome: 'CAPTURED' },
    });
    expect(simRes.ok).toBeTruthy();
    const verifyRes = await apiJson('/api/v1/payments/verify', {
      method: 'POST',
      token: custToken,
      body: {
        bookingId,
        attemptId: ordRes.data.attemptId,
        gatewayOrderId: simRes.data.gatewayOrderId,
        gatewayPaymentId: simRes.data.gatewayPaymentId,
        gatewaySignature: simRes.data.gatewaySignature,
      },
    });
    expect(verifyRes.ok).toBeTruthy();
    await expect(ownerPage.locator('button', { hasText: `Booking ${bookingRef}` })).toContainText('Confirmed');
    await expect(mgrPage.locator('button', { hasText: `Booking ${bookingRef}` })).toContainText('Confirmed');

    // SCENARIO 2: Owner creates Maintenance via UI -> Manager updates live -> Customer availability reflects block
    await ownerPage.getByRole('button', { name: /Add Maintenance/i }).click();
    await ownerPage.locator('#maint-date').fill(targetDateStr);
    await ownerPage.locator('#maint-start').fill('14:00');
    await ownerPage.locator('#maint-end').fill('15:00');
    await ownerPage.locator('#maint-reason').fill('E2E Turf Brushing');
    await ownerPage.getByRole('button', { name: /Create Maintenance Block/i }).click();

    await expect(ownerPage.locator('button', { hasText: 'Maintenance: E2E Turf Brushing' })).toBeVisible();
    await expect(mgrPage.locator('button', { hasText: 'Maintenance: E2E Turf Brushing' })).toBeVisible();

    const availDuringMaint = await apiJson(`/api/v1/grounds/${ground1Id}/availability?date=${targetDateStr}`);
    const slot14 = (availDuringMaint.data.slots as Array<{ startTime: string; status: string }>).find((s) =>
      new Date(s.startTime).getTime() === new Date(istIso(2, 14, 0)).getTime()
    );
    expect(slot14?.status).toBe('UNAVAILABLE');

    // Owner opens Maintenance details drawer, edits reason, and releases maintenance
    await ownerPage.locator('button', { hasText: 'Maintenance: E2E Turf Brushing' }).click();
    await expect(ownerPage.getByRole('dialog', { name: 'Reservation Details' })).toBeVisible();
    await ownerPage.getByRole('button', { name: 'Edit Maintenance' }).click();
    const editReasonInput = ownerPage.getByRole('dialog', { name: 'Edit Maintenance Block' }).locator('input[type="text"]');
    await editReasonInput.click();
    await editReasonInput.press('Control+a');
    await editReasonInput.fill('E2E Turf Brushing v2');
    await ownerPage.getByRole('button', { name: 'Save Changes' }).click();
    await expect(mgrPage.locator('button', { hasText: 'Maintenance: E2E Turf Brushing v2' })).toBeVisible();

    await ownerPage.locator('button', { hasText: 'Maintenance: E2E Turf Brushing v2' }).click();
    await ownerPage.getByRole('button', { name: 'Release Block' }).click();
    await ownerPage.getByRole('button', { name: 'Yes, Release Slot' }).click();
    await expect(mgrPage.locator('button', { hasText: 'Maintenance: E2E Turf Brushing v2' })).toContainText('Cancelled');

    const availAfterRelease = await apiJson(`/api/v1/grounds/${ground1Id}/availability?date=${targetDateStr}`);
    const slot14After = (availAfterRelease.data.slots as Array<{ startTime: string; status: string }>).find(
      (s) => new Date(s.startTime).getTime() === new Date(istIso(2, 14, 0)).getTime()
    );
    expect(slot14After?.status).toBe('AVAILABLE');

    // SCENARIO 3: Owner cancels customer booking -> Manager sees Cancelled live
    await ownerPage.locator('button', { hasText: `Booking ${bookingRef}` }).click();
    await expect(ownerPage.getByRole('dialog', { name: 'Reservation Details' })).toBeVisible();
    await ownerPage.getByRole('button', { name: 'Cancel Booking' }).click();
    await ownerPage.getByPlaceholder(/Heavy rain/i).fill('Rain disruption');
    await ownerPage.getByRole('button', { name: 'Confirm Cancellation' }).click();
    await expect(mgrPage.locator('button', { hasText: `Booking ${bookingRef}` })).toContainText('Cancelled');

    // SCENARIO 4: Week & Month view switching + Mobile responsiveness
    await ownerPage.getByRole('button', { name: 'week', exact: true }).click();
    await expect(ownerPage.getByText(/Week view \(Monday start\)/)).toBeVisible();
    await ownerPage.getByRole('button', { name: 'month', exact: true }).click();
    await expect(ownerPage.getByText(/Month overview \(Monday start\)/)).toBeVisible();
    await ownerPage.getByRole('button', { name: 'day', exact: true }).click();

    await ownerPage.setViewportSize({ width: 390, height: 844 });
    await expect(ownerPage.getByText('Unified Booking & Maintenance Calendar')).toBeVisible();

    // SCENARIO 5: Offline -> missed update -> online reconnection restores state; Membership revocation terminates access
    await mgrCtx.setOffline(true);
    await expect(mgrPage.getByRole('status')).toContainText(/Offline|Polling Fallback|Reconnecting/);

    const hold2Res = await apiJson('/api/v1/bookings/holds', {
      method: 'POST',
      token: custToken,
      headers: { 'Idempotency-Key': `e2e-hold2-${sfx}` },
      body: { groundId: ground1Id, startTime: istIso(2, 16, 0), endTime: istIso(2, 17, 0) },
    });
    const booking2Ref = hold2Res.data.bookingReference as string;

    await mgrCtx.setOffline(false);
    await expect(mgrPage.getByText('Live Sync')).toBeVisible();
    await expect(mgrPage.locator('button', { hasText: `Booking ${booking2Ref}` })).toBeVisible();

    // Revoke Manager membership -> active WS drops & REST calendar returns 403
    const revokeRes = await apiJson(`/api/v1/tenants/${tenantId}/members/${managerUserId}`, {
      method: 'DELETE',
      token: ownerToken,
    });
    expect(revokeRes.status).toBe(200);
    await expect(mgrPage.getByText(/Polling Fallback|Access denied/i).first()).toBeVisible();

    const revokedRestRes = await apiJson(
      `/api/v1/tenants/${tenantId}/calendar?venueId=${venueId}&from=2026-01-01T00:00:00Z&to=2026-01-02T00:00:00Z`,
      { token: mgrToken }
    );
    expect(revokedRestRes.status).toBe(403);

    await ownerCtx.close();
    await mgrCtx.close();
  });
});
