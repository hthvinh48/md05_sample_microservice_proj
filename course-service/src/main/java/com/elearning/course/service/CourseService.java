package com.elearning.course.service;

import com.elearning.course.dto.CourseResponse;
import com.elearning.course.dto.CreateCourseRequest;
import com.elearning.course.entity.Category;
import com.elearning.course.entity.Course;
import com.elearning.course.repository.CategoryRepository;
import com.elearning.course.repository.CourseRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class CourseService {

    private static final String COURSE_SLOTS_KEY_PREFIX = "course:slots:";
    private static final String COURSE_EVENTS_TOPIC = "course.events";

    private final CourseRepository courseRepository;
    private final CategoryRepository categoryRepository;
    private final StringRedisTemplate redisTemplate;
    private final KafkaTemplate<String, String> kafkaTemplate;

    @Transactional(readOnly = true)
    public List<CourseResponse> getPublishedCourses() {
        return courseRepository.findByStatus("PUBLISHED").stream()
                .map(this::toResponse)
                .toList();
    }

    @Transactional(readOnly = true)
    @Cacheable(value = "courses", key = "#courseId")
    public CourseResponse getCourseDetail(UUID courseId) {
        Course course = courseRepository.findById(courseId)
                .orElseThrow(() -> new IllegalArgumentException("Course not found: " + courseId));

        if (course.isLimitedSlot()) {
            String slotsKey = COURSE_SLOTS_KEY_PREFIX + course.getId();
            int available = Math.max(0, course.getMaxStudents() - course.getEnrolledCount());
            redisTemplate.opsForValue().setIfAbsent(slotsKey, String.valueOf(available));
        }

        return toResponse(course);
    }

    @Transactional
    public CourseResponse createCourse(UUID instructorId, CreateCourseRequest request) {
        Category category = categoryRepository.findById(request.categoryId())
                .orElseThrow(() -> new IllegalArgumentException("Category not found"));

        Course course = Course.builder()
                .instructorId(instructorId)
                .category(category)
                .title(request.title())
                .slug(request.slug())
                .description(request.description())
                .price(request.price())
                .limitedSlot(request.limitedSlot())
                .maxStudents(request.maxStudents())
                .status("PUBLISHED")
                .build();

        course = courseRepository.save(course);

        if (course.isLimitedSlot()) {
            redisTemplate.opsForValue().set(
                    COURSE_SLOTS_KEY_PREFIX + course.getId(),
                    String.valueOf(course.getMaxStudents())
            );
        }

        return toResponse(course);
    }

    @Transactional
    @CacheEvict(value = "courses", key = "#courseId")
    public CourseResponse publishOrUpdateStatus(UUID courseId, String status) {
        Course course = courseRepository.findById(courseId)
                .orElseThrow(() -> new IllegalArgumentException("Course not found: " + courseId));
        course.setStatus(status);
        course.setUpdatedAt(LocalDateTime.now());
        course = courseRepository.save(course);

        kafkaTemplate.send(COURSE_EVENTS_TOPIC, courseId.toString(),
                "{\"eventType\":\"COURSE_UPDATED\",\"courseId\":\"" + courseId + "\"}");

        return toResponse(course);
    }

    @Transactional
    @CacheEvict(value = "courses", key = "#courseId")
    public void incrementEnrolledCount(UUID courseId) {
        Course course = courseRepository.findById(courseId).orElse(null);
        if (course != null) {
            course.setEnrolledCount(course.getEnrolledCount() + 1);
            course.setUpdatedAt(LocalDateTime.now());
            courseRepository.save(course);
        }
    }

    private CourseResponse toResponse(Course course) {
        int availableSlots = course.isLimitedSlot()
                ? Math.max(0, course.getMaxStudents() - course.getEnrolledCount())
                : -1;

        List<CourseResponse.SectionDto> sectionDtos = course.getSections().stream()
                .map(s -> new CourseResponse.SectionDto(
                        s.getId(),
                        s.getTitle(),
                        s.getSortOrder(),
                        s.getLessons().stream()
                                .map(l -> new CourseResponse.LessonDto(
                                        l.getId(),
                                        l.getTitle(),
                                        l.getVideoUrl(),
                                        l.getDurationSeconds(),
                                        l.isPreview(),
                                        l.getSortOrder()
                                ))
                                .toList()
                ))
                .toList();

        return new CourseResponse(
                course.getId(),
                course.getInstructorId(),
                course.getCategory().getName(),
                course.getTitle(),
                course.getSlug(),
                course.getDescription(),
                course.getPrice(),
                course.isLimitedSlot(),
                course.getMaxStudents(),
                course.getEnrolledCount(),
                availableSlots,
                course.getStatus(),
                sectionDtos
        );
    }
}
