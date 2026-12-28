package com.lakshya.bms.dto;

import com.lakshya.bms.entity.SeatType;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;

// one row of the layout: {"label":"A","seats":14,"type":"CLASSIC"}
public record SeatRowRequest(
        @NotNull(message = "label is required")
        @Pattern(regexp = "[A-Z]{1,2}", message = "label must be 1 or 2 capital letters, like A or AA")
        String label,

        @NotNull(message = "seats is required")
        @Positive(message = "seats must be greater than 0")
        @Max(value = 100, message = "seats must be at most 100")
        Integer seats,

        @NotNull(message = "type is required")
        SeatType type) {}   // JSON "PRIME" becomes SeatType.PRIME; an unknown name fails as unreadable JSON