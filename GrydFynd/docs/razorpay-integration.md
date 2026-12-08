# GrydFynd — Razorpay Adapter & Activation Guide (M9A)

## 1. Adapter Architecture

- **Contract:** `com.grydfynd.payment.gateway.PaymentGateway`
- **Production Adapter:** `com.grydfynd.payment.gateway.RazorpayPaymentGateway` (Spring `RestClient` with configurable `connectTimeoutMs` / `readTimeoutMs`, HTTP Basic auth `keyId:keySecret`, and constant-time HMAC-SHA256 verification via `HmacSignatureVerifier`).
- **Gateway Registry:** `com.grydfynd.payment.gateway.PaymentGatewayRegistry` selects `RAZORPAY` when `PAYMENT_GATEWAY_ENABLED=true`, or `SIMULATED_DEV` ONLY under `dev`/`test` profiles when `PAYMENT_SIMULATED_ENABLED=true`.
- **Startup Safety Validation:** `PaymentProperties.validateConfiguration()` enforces:
  - Fails startup if `PAYMENT_GATEWAY_ENABLED=true` with blank `RAZORPAY_KEY_ID`, `RAZORPAY_KEY_SECRET`, or `RAZORPAY_WEBHOOK_SECRET`.
  - Throws `IllegalStateException` if `PAYMENT_SIMULATED_ENABLED=true` while `prod` or `production` Spring profile is active.
  - Never logs secrets (`keySecret`, `webhookSecret`) or returns them to the frontend (`publicCheckoutKey()` returns `keyId` only).

---

## 2. Signature Verification Algorithms

1. **Checkout Callback (`POST /api/v1/payments/verify`):**
   - Computes `HMAC_SHA256(gateway_order_id + "|" + gateway_payment_id, RAZORPAY_KEY_SECRET)` in lowercase hex and compares with constant-time `MessageDigest.isEqual`.
   - Always cross-checks authoritative `GET /payments/{paymentId}` (`order_id`, `amount`, `currency`, `status == captured`) outside DB locks before confirming.
2. **Webhook Inbox (`POST /api/v1/webhooks/razorpay`):**
   - Computes `HMAC_SHA256(exact_raw_request_body, RAZORPAY_WEBHOOK_SECRET)` against `X-Razorpay-Signature`.
   - Rejects tampered/unsigned payloads with `401 Unauthorized` before persisting.
   - Minimizes PII (`email`, `contact`, `notes`) in `webhook_events.sanitized_payload` alongside `payload_sha256`.

---

## 3. Environment Variables & Safe Defaults

```env
PAYMENT_GATEWAY_ENABLED=false
PAYMENT_SIMULATED_ENABLED=false
RAZORPAY_TEST_MODE=true
RAZORPAY_BASE_URL=https://api.razorpay.com/v1
RAZORPAY_KEY_ID=
RAZORPAY_KEY_SECRET=
RAZORPAY_WEBHOOK_SECRET=
```

---

## 4. Simulated Dev Gateway Restrictions

`SimulatedPaymentGateway` + `SimulatedGatewayController`:
- Annotated strictly with `@Profile({"dev", "test"})` and disabled by default (`PAYMENT_SIMULATED_ENABLED=false`).
- Writes `gateway_name = 'SIMULATED_DEV'`, `is_simulated = true`, and `payment_records.verification_type = 'SIMULATED_DEV'` — never fabricating `GATEWAY_VERIFIED` or Razorpay provider records.
- Checkout UI displays a prominent amber banner identifying non-production simulated transactions.

---

## 5. Activating Real Razorpay Test Sandbox (When Credentials Are Available)

1. Provision Razorpay **Test Mode** API keys (`rzp_test_...`) and Webhook Secret from Razorpay Dashboard.
2. Set `PAYMENT_GATEWAY_ENABLED=true`, `PAYMENT_SIMULATED_ENABLED=false`, `RAZORPAY_TEST_MODE=true`, `RAZORPAY_KEY_ID`, `RAZORPAY_KEY_SECRET`, and `RAZORPAY_WEBHOOK_SECRET` in local `.env` (never commit secrets).
3. Configure Razorpay webhook URL `/api/v1/webhooks/razorpay` (via tunnel/ngrok in local dev) subscribing to `payment.captured`, `payment.authorized`, `payment.failed`, and `order.paid`.
4. Current verification status:
   - **WireMock Adapter & Contract Verification:** Complete & passing (`PaymentGatewayWireMockIntegrationTest` & `RefundGatewayAndWebhookWireMockIntegrationTest` covering Orders, Payments, Refunds, & Refund Webhooks).
   - **Production Refund Safeguard:** `PAYMENT_PRODUCTION_REFUND_ENABLED=false` by default; production profiles block real Razorpay refund execution until commercial approval.
   - **Live Razorpay Sandbox Verification:** **BLOCKED — CREDENTIALS REQUIRED**.
