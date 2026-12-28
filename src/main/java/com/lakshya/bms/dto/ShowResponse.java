package com.lakshya.bms.dto;

import java.math.BigDecimal;
import java.time.LocalDateTime;

import com.lakshya.bms.entity.Screen;
import com.lakshya.bms.entity.Show;
import com.lakshya.bms.entity.Theatre;

public record ShowResponse(Long id, Long movieId, Long theatreId, String theatreName, Long screenId, String screenName,
                           LocalDateTime startTime, LocalDateTime endTime, BigDecimal price) {

    // needs the show's movie, screen and theatre loaded (see @EntityGraph in ShowRepository)
    public static ShowResponse from(Show show) {
        Screen screen = show.getScreen();
        Theatre theatre = screen.getTheatre();
        return new ShowResponse(
                show.getId(),
                show.getMovie().getId(),
                theatre.getId(),
                theatre.getName(),
                screen.getId(),
                screen.getName(),
                show.getStartTime(),
                show.getStartTime().plusMinutes(show.getMovie().getDurationMinutes()),   // endTime is derived
                show.getPrice());
    }
}