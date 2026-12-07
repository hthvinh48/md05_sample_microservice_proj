package com.elearning.order.dto;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.UUID;

public record OrderResponse(
        UUID orderId,
        String orderCode,
        UUID courseId,
        BigDecimal totalAmount,
        String status,
        LocalDateTime holdExpiresAt,
        String paymentUrl
) {}
