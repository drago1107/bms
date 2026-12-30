package com.lakshya.bms.dto;

import java.math.BigDecimal;
import java.util.Map;

import com.lakshya.bms.entity.SeatType;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;

// new prices for an existing show: {"prices": {"CLASSIC": 280, "PRIME": 400, "RECLINER": 650}}
public record ShowPricesRequest(
        @NotEmpty(message = "prices are required")
        Map<SeatType,
            @NotNull(message = "price is required")
            @DecimalMin(value = "0.0", inclusive = false, message = "price must be greater than 0")
            @Digits(integer = 5, fraction = 2, message = "price must have at most 5 digits and 2 decimals")
            BigDecimal> prices) {}