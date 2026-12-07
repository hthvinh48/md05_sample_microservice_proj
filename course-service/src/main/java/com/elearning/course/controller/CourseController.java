package com.elearning.course.controller;

import com.elearning.course.dto.CourseResponse;
import com.elearning.course.dto.CreateCourseRequest;
import com.elearning.course.entity.Category;
import com.elearning.course.repository.CategoryRepository;
import com.elearning.course.service.CourseService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1")
@RequiredArgsConstructor
public class CourseController {

    private final CourseService courseService;
    private final CategoryRepository categoryRepository;

    @GetMapping("/courses")
    public ResponseEntity<List<CourseResponse>> listPublishedCourses() {
        return ResponseEntity.ok(courseService.getPublishedCourses());
    }

    @GetMapping("/courses/{id}")
    public ResponseEntity<CourseResponse> getCourseDetail(@PathVariable UUID id) {
        return ResponseEntity.ok(courseService.getCourseDetail(id));
    }

    @PostMapping("/courses")
    public ResponseEntity<CourseResponse> createCourse(
            @RequestHeader("X-User-Id") UUID instructorId,
            @Valid @RequestBody CreateCourseRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(courseService.createCourse(instructorId, request));
    }

    @PatchMapping("/courses/{id}/status")
    public ResponseEntity<CourseResponse> updateStatus(
            @PathVariable UUID id,
            @RequestParam String status) {
        return ResponseEntity.ok(courseService.publishOrUpdateStatus(id, status));
    }

    @GetMapping("/categories")
    public ResponseEntity<List<Category>> listCategories() {
        return ResponseEntity.ok(categoryRepository.findAll());
    }
}
