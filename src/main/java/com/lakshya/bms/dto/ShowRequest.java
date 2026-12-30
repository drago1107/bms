package com.lakshya.bms.dto;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.Map;

import com.lakshya.bms.entity.SeatType;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;

public record ShowRequest(
        @NotNull(message = "screenId is required")
        Long screenId,

        // the theatre's LOCAL time. "Is it in the future?" is checked in ShowService, in the theatre's time zone
        @NotNull(message = "startTime is required")
        LocalDateTime startTime,

        // {"CLASSIC": 250, "PRIME": 350, "RECLINER": 600}: one price per seat type on the screen
        // the rules on BigDecimal apply to EVERY value in the map
        @NotEmpty(message = "prices are required")
        Map<SeatType,
            @NotNull(message = "price is required")
            @DecimalMin(value = "0.0", inclusive = false, message = "price must be greater than 0")
            @Digits(integer = 5, fraction = 2, message = "price must have at most 5 digits and 2 decimals")
            BigDecimal> prices) {}