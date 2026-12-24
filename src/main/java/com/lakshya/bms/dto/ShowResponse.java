package com.lakshya.bms.dto;

import java.math.BigDecimal;
import java.time.LocalDateTime;

import com.lakshya.bms.entity.Movie;
import com.lakshya.bms.entity.Show;

public record ShowResponse(Long id, Long movieId, String theatre,
                           LocalDateTime startTime, LocalDateTime endTime, BigDecimal price) {

    // endTime is not stored: it is worked out from the movie's length every time
    public static ShowResponse from(Show show, Movie movie) {
        return new ShowResponse(
                show.getId(),
                show.getMovieId(),
                show.getTheatre(),
                show.getStartTime(),
                show.getStartTime().plusMinutes(movie.getDurationMinutes()),
                show.getPrice());
    }
}