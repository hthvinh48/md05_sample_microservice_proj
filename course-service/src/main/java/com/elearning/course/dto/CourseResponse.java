package com.elearning.course.dto;

import java.io.Serializable;
import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

public record CourseResponse(
        UUID id,
        UUID instructorId,
        String categoryName,
        String title,
        String slug,
        String description,
        BigDecimal price,
        boolean limitedSlot,
        int maxStudents,
        int enrolledCount,
        int availableSlots,
        String status,
        List<SectionDto> sections
) implements Serializable {

    public record SectionDto(
            UUID id,
            String title,
            int sortOrder,
            List<LessonDto> lessons
    ) implements Serializable {}

    public record LessonDto(
            UUID id,
            String title,
            String videoUrl,
            int durationSeconds,
            boolean preview,
            int sortOrder
    ) implements Serializable {}
}
