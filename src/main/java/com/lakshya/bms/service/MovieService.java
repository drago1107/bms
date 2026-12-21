package com.lakshya.bms.service;

import java.util.ArrayList;
import java.util.List;

import org.springframework.stereotype.Service;

import com.lakshya.bms.dto.MovieRequest;
import com.lakshya.bms.dto.MovieResponse;
import com.lakshya.bms.entity.Movie;
import com.lakshya.bms.exception.MovieNotFoundException;
import com.lakshya.bms.repository.MovieRepository;

@Service
public class MovieService {
    private final MovieRepository movieRepository;

    public MovieService(MovieRepository movieRepository) {
        this.movieRepository = movieRepository;
    }

    public MovieResponse create(MovieRequest request) {
        Movie movie = new Movie(request.title(), request.language(), request.durationMinutes(), request.genre());
        return MovieResponse.from(movieRepository.save(movie));
    }

    public List<MovieResponse> findAll() {
        List<MovieResponse> result = new ArrayList<>();
        for (Movie movie : movieRepository.findAll()) {
            result.add(MovieResponse.from(movie));
        }
        return result;
    }

    public MovieResponse findById(Long id) {
        return MovieResponse.from(findOrThrow(id));
    }

    public MovieResponse update(Long id, MovieRequest request) {
        Movie movie = findOrThrow(id);
        movie.setTitle(request.title());
        movie.setLanguage(request.language());
        movie.setDurationMinutes(request.durationMinutes());
        movie.setGenre(request.genre());
        return MovieResponse.from(movieRepository.save(movie));
    }

    public void delete(Long id) {
        if (!movieRepository.existsById(id)) {
            throw new MovieNotFoundException(id);
        }
        movieRepository.deleteById(id);
    }

    private Movie findOrThrow(Long id) {
        return movieRepository.findById(id)
                .orElseThrow(() -> new MovieNotFoundException(id));
    }
}