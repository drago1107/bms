package com.lakshya.bms.dto;

import com.lakshya.bms.entity.Movie;

public record MovieResponse(Long id, String title, String language, int durationMinutes, String genre) {

    // convert a stored Movie into the response shape
    public static MovieResponse from(Movie movie) {
        return new MovieResponse(
                movie.getId(),
                movie.getTitle(),
                movie.getLanguage(),
                movie.getDurationMinutes(),
                movie.getGenre());
    }
}