package com.elearning.order.repository;

import com.elearning.order.entity.Order;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface OrderRepository extends JpaRepository<Order, UUID> {
    Optional<Order> findByOrderCode(String orderCode);
    List<Order> findByStatusAndHoldExpiresAtBefore(String status, LocalDateTime time);
}
