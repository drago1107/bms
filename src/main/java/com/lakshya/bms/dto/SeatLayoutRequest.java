package com.lakshya.bms.dto;

import java.util.List;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

// the whole layout of a screen, row by row
public record SeatLayoutRequest(
        @NotEmpty(message = "rows must not be empty")
        @Size(max = 50, message = "at most 50 rows")
        List<@NotNull(message = "a row must not be null") @Valid SeatRowRequest> rows) {}