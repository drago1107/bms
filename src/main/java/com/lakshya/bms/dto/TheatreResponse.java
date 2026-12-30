package com.lakshya.bms.dto;

import com.lakshya.bms.entity.Theatre;

public record TheatreResponse(Long id, String name, String city, String zoneId) {

    public static TheatreResponse from(Theatre theatre) {
        return new TheatreResponse(theatre.getId(), theatre.getName(), theatre.getCity(),
                theatre.getZoneId().getId());
    }
}