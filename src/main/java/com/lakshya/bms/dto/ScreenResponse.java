package com.lakshya.bms.dto;

import com.lakshya.bms.entity.Screen;

public record ScreenResponse(Long id, Long theatreId, String name) {

    // getTheatre().getId() is safe even if the theatre is a lazy proxy: the proxy already knows its id
    public static ScreenResponse from(Screen screen) {
        return new ScreenResponse(screen.getId(), screen.getTheatre().getId(), screen.getName());
    }
}