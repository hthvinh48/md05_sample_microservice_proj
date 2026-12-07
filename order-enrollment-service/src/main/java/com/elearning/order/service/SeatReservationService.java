package com.elearning.order.service;

import lombok.RequiredArgsConstructor;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.util.UUID;

/**
 * Handles concurrency-safe seat reservation in Redis using a distributed lock,
 * atomic slot decrement, and a 15-minute hold TTL.
 */
@Service
@RequiredArgsConstructor
public class SeatReservationService {

    private static final String LOCK_PREFIX = "lock:course:";
    private static final String SLOTS_PREFIX = "course:slots:";
    private static final String HOLD_PREFIX = "seat:hold:";
    private static final Duration HOLD_TTL = Duration.ofMinutes(15);

    private final StringRedisTemplate redisTemplate;

    public boolean tryReserveSeat(UUID courseId, UUID orderId, int fallbackAvailableSlots) {
        String lockKey = LOCK_PREFIX + courseId;
        String lockToken = UUID.randomUUID().toString();

        Boolean acquired = redisTemplate.opsForValue()
                .setIfAbsent(lockKey, lockToken, Duration.ofSeconds(5));
        if (!Boolean.TRUE.equals(acquired)) {
            throw new IllegalStateException("System busy, please retry seat reservation");
        }

        try {
            String slotsKey = SLOTS_PREFIX + courseId;
            redisTemplate.opsForValue().setIfAbsent(slotsKey, String.valueOf(fallbackAvailableSlots));

            Long remaining = redisTemplate.opsForValue().decrement(slotsKey);
            if (remaining == null || remaining < 0) {
                redisTemplate.opsForValue().increment(slotsKey);
                return false;
            }

            redisTemplate.opsForValue().set(HOLD_PREFIX + orderId, courseId.toString(), HOLD_TTL);
            return true;
        } finally {
            String currentToken = redisTemplate.opsForValue().get(lockKey);
            if (lockToken.equals(currentToken)) {
                redisTemplate.delete(lockKey);
            }
        }
    }

    public void confirmSeat(UUID orderId) {
        redisTemplate.delete(HOLD_PREFIX + orderId);
    }

    public void releaseSeat(UUID courseId, UUID orderId) {
        String holdKey = HOLD_PREFIX + orderId;
        Boolean deleted = redisTemplate.delete(holdKey);
        if (Boolean.TRUE.equals(deleted)) {
            redisTemplate.opsForValue().increment(SLOTS_PREFIX + courseId);
        }
    }
}
