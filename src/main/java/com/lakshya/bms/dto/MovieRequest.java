package com.lakshya.bms.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

public record MovieRequest(
        @NotBlank(message = "title is required")
        @Size(max = 200, message = "title must be at most 200 characters")
        String title,

        @NotBlank(message = "language is required")
        @Size(max = 50, message = "language must be at most 50 characters")
        String language,

        @NotNull(message = "durationMinutes is required")
        @Positive(message = "durationMinutes must be greater than 0")
        @Max(value = 600, message = "durationMinutes must be at most 600")
        Integer durationMinutes,

        @NotBlank(message = "genre is required")
        @Size(max = 50, message = "genre must be at most 50 characters")
        String genre) {}