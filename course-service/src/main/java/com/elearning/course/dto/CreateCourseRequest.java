package com.elearning.course.dto;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

import java.math.BigDecimal;
import java.util.UUID;

public record CreateCourseRequest(
        @NotNull UUID categoryId,
        @NotBlank String title,
        @NotBlank String slug,
        String description,
        @NotNull @DecimalMin("0.0") BigDecimal price,
        boolean limitedSlot,
        int maxStudents
) {}
