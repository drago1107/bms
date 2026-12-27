package com.lakshya.bms.dto;

import java.math.BigDecimal;
import java.time.LocalDateTime;

import com.lakshya.bms.entity.Show;

public record ShowResponse(Long id, Long movieId, String theatre,
                           LocalDateTime startTime, LocalDateTime endTime, BigDecimal price) {

    // endTime is not stored: it is worked out from the movie's length every time
    // (the show's movie must already be loaded, see @EntityGraph in ShowRepository)
    public static ShowResponse from(Show show) {
        return new ShowResponse(
                show.getId(),
                show.getMovie().getId(),
                show.getTheatre(),
                show.getStartTime(),
                show.getStartTime().plusMinutes(show.getMovie().getDurationMinutes()),
                show.getPrice());
    }
}