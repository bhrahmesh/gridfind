package com.grydfynd.payment.controller;

import com.grydfynd.payment.dto.WebhookReceiptResponse;
import com.grydfynd.payment.service.WebhookProcessingService;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/webhooks")
public class WebhookController {

    private final WebhookProcessingService webhookProcessingService;

    public WebhookController(WebhookProcessingService webhookProcessingService) {
        this.webhookProcessingService = webhookProcessingService;
    }

    /**
     * Authoritative Razorpay webhook endpoint.
     * Verifies X-Razorpay-Signature against exact unmodified raw body bytes/UTF-8 string.
     */
    @PostMapping("/razorpay")
    public ResponseEntity<WebhookReceiptResponse> receiveRazorpayWebhook(
            @RequestBody String rawBody,
            @RequestHeader(value = "X-Razorpay-Signature", required = false) String signature,
            @RequestHeader(value = "X-Razorpay-Event-Id", required = false) String eventId) {
        WebhookReceiptResponse response =
                webhookProcessingService.receiveRazorpayWebhook(rawBody, signature, eventId);
        return ResponseEntity.ok(response);
    }
}
