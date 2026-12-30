package com.lakshya.bms.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record TheatreRequest(
        @NotBlank(message = "name is required")
        @Size(max = 100, message = "name must be at most 100 characters")
        String name,

        @NotBlank(message = "city is required")
        @Size(max = 50, message = "city must be at most 50 characters")
        String city,

        // an IANA time zone name, like "Asia/Kolkata" or "America/New_York" (checked in TheatreService)
        @NotBlank(message = "zoneId is required")
        @Size(max = 50, message = "zoneId must be at most 50 characters")
        String zoneId) {}