package com.elearning.order.controller;

import com.elearning.order.dto.CreateOrderRequest;
import com.elearning.order.dto.OrderResponse;
import com.elearning.order.dto.PaymentWebhookRequest;
import com.elearning.order.service.OrderEnrollmentService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.UUID;

@RestController
@RequestMapping("/api/v1")
@RequiredArgsConstructor
public class OrderController {

    private final OrderEnrollmentService orderEnrollmentService;

    @PostMapping("/orders")
    public ResponseEntity<OrderResponse> createOrder(
            @RequestHeader("X-User-Id") UUID userId,
            @Valid @RequestBody CreateOrderRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(orderEnrollmentService.createOrder(userId, request));
    }

    @PostMapping("/payments/webhook")
    public ResponseEntity<Void> paymentWebhook(@Valid @RequestBody PaymentWebhookRequest webhook) {
        orderEnrollmentService.handlePaymentWebhook(webhook);
        return ResponseEntity.ok().build();
    }
}
