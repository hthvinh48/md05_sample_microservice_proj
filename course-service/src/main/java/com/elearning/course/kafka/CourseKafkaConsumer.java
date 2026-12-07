package com.elearning.course.kafka;

import com.elearning.course.service.CourseService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

@Slf4j
@Component
@RequiredArgsConstructor
public class CourseKafkaConsumer {

    private static final Pattern COURSE_ID_PATTERN = Pattern.compile("\"courseId\"\\s*:\\s*\"([^\"]+)\"");

    private final CourseService courseService;

    @KafkaListener(topics = "order.events", groupId = "course-service-group")
    public void handleOrderEvent(String message) {
        log.info("Received order event in course-service: {}", message);
        if (message.contains("\"ORDER_PAID\"")) {
            Matcher matcher = COURSE_ID_PATTERN.matcher(message);
            if (matcher.find()) {
                UUID courseId = UUID.fromString(matcher.group(1));
                courseService.incrementEnrolledCount(courseId);
                log.info("Incremented enrolled_count and evicted cache for courseId={}", courseId);
            }
        }
    }
}
