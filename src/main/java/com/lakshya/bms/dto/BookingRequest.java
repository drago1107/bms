package com.lakshya.bms.dto;

import java.util.List;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

// {"customerName": "Lakshya", "seatIds": [5, 6, 7]}   (seat ids come from GET /shows/{id}/seats)
public record BookingRequest(
        @NotBlank(message = "customerName is required")
        @Size(max = 100, message = "customerName must be at most 100 characters")
        String customerName,

        @NotEmpty(message = "seatIds must not be empty")
        @Size(max = 10, message = "at most 10 seats per booking")
        List<@NotNull(message = "a seat id must not be null") Long> seatIds) {}