package com.elearning.order.dto;

import java.math.BigDecimal;
import java.util.UUID;

public record CourseInfoDto(
        UUID id,
        String title,
        BigDecimal price,
        boolean limitedSlot,
        int maxStudents,
        int enrolledCount,
        int availableSlots,
        String status
) {}
