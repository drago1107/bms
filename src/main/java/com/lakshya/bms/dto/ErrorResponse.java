package com.lakshya.bms.dto;

import java.util.Map;

public record ErrorResponse(int status, String message, Map<String, String> errors) {

    // for errors that are not about specific fields (404, bad JSON)
    public ErrorResponse(int status, String message) {
        this(status, message, Map.of());
    }
}