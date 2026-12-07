package com.elearning.order.dto;

import jakarta.validation.constraints.NotBlank;

public record PaymentWebhookRequest(
        @NotBlank String orderCode,
        @NotBlank String transactionRef,
        boolean success
) {}
