package com.elearning.order.service;

import com.elearning.order.dto.CourseInfoDto;
import com.elearning.order.dto.CreateOrderRequest;
import com.elearning.order.dto.OrderResponse;
import com.elearning.order.dto.PaymentWebhookRequest;
import com.elearning.order.entity.*;
import com.elearning.order.repository.*;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.client.RestClient;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

@Slf4j
@Service
public class OrderEnrollmentService {

    private static final String ORDER_EVENTS_TOPIC = "order.events";

    private final OrderRepository orderRepository;
    private final PaymentRepository paymentRepository;
    private final EnrollmentRepository enrollmentRepository;
    private final LessonProgressRepository lessonProgressRepository;
    private final SeatReservationService seatReservationService;
    private final RestClient.Builder loadBalancedRestClientBuilder;
    private final KafkaTemplate<String, String> kafkaTemplate;

    public OrderEnrollmentService(
            OrderRepository orderRepository,
            PaymentRepository paymentRepository,
            EnrollmentRepository enrollmentRepository,
            LessonProgressRepository lessonProgressRepository,
            SeatReservationService seatReservationService,
            @Qualifier("loadBalancedRestClientBuilder") RestClient.Builder loadBalancedRestClientBuilder,
            KafkaTemplate<String, String> kafkaTemplate) {
        this.orderRepository = orderRepository;
        this.paymentRepository = paymentRepository;
        this.enrollmentRepository = enrollmentRepository;
        this.lessonProgressRepository = lessonProgressRepository;
        this.seatReservationService = seatReservationService;
        this.loadBalancedRestClientBuilder = loadBalancedRestClientBuilder;
        this.kafkaTemplate = kafkaTemplate;
    }

    @Transactional
    public OrderResponse createOrder(UUID userId, CreateOrderRequest request) {
        if (enrollmentRepository.existsByUserIdAndCourseId(userId, request.courseId())) {
            throw new IllegalArgumentException("You are already enrolled in this course");
        }

        CourseInfoDto course = loadBalancedRestClientBuilder.build()
                .get()
                .uri("http://course-service/api/v1/courses/{id}", request.courseId())
                .retrieve()
                .body(CourseInfoDto.class);

        if (course == null || !"PUBLISHED".equals(course.status())) {
            throw new IllegalArgumentException("Course is not available for purchase");
        }

        LocalDateTime holdExpiresAt = LocalDateTime.now().plusMinutes(15);
        String orderCode = "ORD-" + System.currentTimeMillis();
        Order order = Order.builder()
                .userId(userId)
                .orderCode(orderCode)
                .totalAmount(course.price())
                .status("PENDING")
                .holdExpiresAt(holdExpiresAt)
                .build();

        OrderItem item = OrderItem.builder()
                .order(order)
                .courseId(course.id())
                .priceAtPurchase(course.price())
                .build();
        order.getItems().add(item);
        order = orderRepository.save(order);

        if (course.limitedSlot()) {
            boolean reserved = seatReservationService.tryReserveSeat(
                    course.id(), order.getId(), course.availableSlots());
            if (!reserved) {
                throw new IllegalStateException("Course has reached maximum capacity (out of seats)");
            }
        }

        Payment payment = Payment.builder()
                .order(order)
                .provider(request.paymentProvider().toUpperCase())
                .amount(course.price())
                .status("INIT")
                .build();
        paymentRepository.save(payment);

        String mockPaymentUrl = "https://sandbox-pay.elearning.vn/checkout?orderCode=" + orderCode;
        return new OrderResponse(order.getId(), orderCode, course.id(), course.price(),
                order.getStatus(), holdExpiresAt, mockPaymentUrl);
    }

    @Transactional
    public void handlePaymentWebhook(PaymentWebhookRequest webhook) {
        Order order = orderRepository.findByOrderCode(webhook.orderCode())
                .orElseThrow(() -> new IllegalArgumentException("Order not found: " + webhook.orderCode()));

        if (!"PENDING".equals(order.getStatus())) {
            return;
        }

        Payment payment = paymentRepository.findByOrderId(order.getId())
                .orElseThrow(() -> new IllegalStateException("Payment record missing"));

        UUID courseId = order.getItems().get(0).getCourseId();

        if (webhook.success()) {
            order.setStatus("PAID");
            payment.setStatus("SUCCESS");
            payment.setTransactionRef(webhook.transactionRef());
            payment.setPaidAt(LocalDateTime.now());
            orderRepository.save(order);
            paymentRepository.save(payment);

            seatReservationService.confirmSeat(order.getId());

            Enrollment enrollment = Enrollment.builder()
                    .userId(order.getUserId())
                    .courseId(courseId)
                    .orderId(order.getId())
                    .status("ACTIVE")
                    .progressPercent(BigDecimal.ZERO)
                    .build();
            enrollmentRepository.save(enrollment);

            String eventPayload = String.format(
                    "{\"eventType\":\"ORDER_PAID\",\"orderId\":\"%s\",\"courseId\":\"%s\",\"userId\":\"%s\"}",
                    order.getId(), courseId, order.getUserId());
            kafkaTemplate.send(ORDER_EVENTS_TOPIC, order.getId().toString(), eventPayload);
        } else {
            order.setStatus("FAILED");
            payment.setStatus("FAILED");
            orderRepository.save(order);
            paymentRepository.save(payment);
            seatReservationService.releaseSeat(courseId, order.getId());
        }
    }

    @Scheduled(fixedDelay = 60000)
    @Transactional
    public void expirePendingOrders() {
        List<Order> expiredOrders = orderRepository
                .findByStatusAndHoldExpiresAtBefore("PENDING", LocalDateTime.now());

        for (Order order : expiredOrders) {
            order.setStatus("EXPIRED");
            orderRepository.save(order);

            order.getItems().forEach(item ->
                    seatReservationService.releaseSeat(item.getCourseId(), order.getId()));

            String eventPayload = String.format(
                    "{\"eventType\":\"ORDER_EXPIRED\",\"orderId\":\"%s\"}", order.getId());
            kafkaTemplate.send(ORDER_EVENTS_TOPIC, order.getId().toString(), eventPayload);
            log.info("Expired unpaid order and released seat hold: {}", order.getOrderCode());
        }
    }

    @Transactional(readOnly = true)
    public List<Enrollment> getMyEnrollments(UUID userId) {
        return enrollmentRepository.findByUserId(userId);
    }

    @Transactional
    public LessonProgress updateLessonProgress(
            UUID userId, UUID enrollmentId, UUID lessonId, int watchedSeconds, boolean completed) {
        Enrollment enrollment = enrollmentRepository.findById(enrollmentId)
                .orElseThrow(() -> new IllegalArgumentException("Enrollment not found"));

        if (!enrollment.getUserId().equals(userId)) {
            throw new IllegalArgumentException("Forbidden: enrollment belongs to another user");
        }

        LessonProgress progress = lessonProgressRepository
                .findByEnrollmentIdAndLessonId(enrollmentId, lessonId)
                .orElse(LessonProgress.builder()
                        .enrollmentId(enrollmentId)
                        .lessonId(lessonId)
                        .build());

        progress.setLastWatchedSecond(watchedSeconds);
        if (completed) {
            progress.setCompleted(true);
        }
        progress.setUpdatedAt(LocalDateTime.now());
        return lessonProgressRepository.save(progress);
    }
}
