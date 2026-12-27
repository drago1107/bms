package com.lakshya.bms.dto;

import java.util.List;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

// many shows of one movie, created together: all of them or none
public record ShowBatchRequest(
        @NotEmpty(message = "shows must not be empty")
        @Size(max = 50, message = "at most 50 shows per batch")
        List<@NotNull(message = "a show must not be null") @Valid ShowRequest> shows) {}   // @Valid: check every show inside the list too