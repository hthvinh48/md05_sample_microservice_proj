package com.elearning.order.controller;

import com.elearning.order.entity.Enrollment;
import com.elearning.order.entity.LessonProgress;
import com.elearning.order.service.OrderEnrollmentService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/enrollments")
@RequiredArgsConstructor
public class EnrollmentController {

    private final OrderEnrollmentService orderEnrollmentService;

    @GetMapping("/my")
    public ResponseEntity<List<Enrollment>> getMyEnrollments(@RequestHeader("X-User-Id") UUID userId) {
        return ResponseEntity.ok(orderEnrollmentService.getMyEnrollments(userId));
    }

    @PutMapping("/{enrollmentId}/lessons/{lessonId}/progress")
    public ResponseEntity<LessonProgress> updateProgress(
            @RequestHeader("X-User-Id") UUID userId,
            @PathVariable UUID enrollmentId,
            @PathVariable UUID lessonId,
            @RequestParam(defaultValue = "0") int watchedSeconds,
            @RequestParam(defaultValue = "false") boolean completed) {
        return ResponseEntity.ok(orderEnrollmentService.updateLessonProgress(
                userId, enrollmentId, lessonId, watchedSeconds, completed));
    }
}
