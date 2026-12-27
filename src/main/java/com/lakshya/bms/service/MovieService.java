package com.lakshya.bms.service;

import java.util.ArrayList;
import java.util.List;

import org.springframework.stereotype.Service;
import org.springframework.data.domain.Sort;
import org.springframework.transaction.annotation.Transactional;

import com.lakshya.bms.dto.MovieRequest;
import com.lakshya.bms.dto.MovieResponse;
import com.lakshya.bms.entity.Movie;
import com.lakshya.bms.exception.ConflictException;
import com.lakshya.bms.exception.MovieNotFoundException;
import com.lakshya.bms.repository.MovieRepository;
import com.lakshya.bms.repository.ShowRepository;

@Service
public class MovieService {
    private final MovieRepository movieRepository;
    private final ShowRepository showRepository;
    private final ShowClashChecker clashChecker;

    public MovieService(MovieRepository movieRepository, ShowRepository showRepository,
                        ShowClashChecker clashChecker) {
        this.movieRepository = movieRepository;
        this.showRepository = showRepository;
        this.clashChecker = clashChecker;
    }
    @Transactional
    public MovieResponse create(MovieRequest request) {
        Movie movie = new Movie(request.title(), request.language(), request.durationMinutes(), request.genre());
        return MovieResponse.from(movieRepository.save(movie));
    }

    public List<MovieResponse> findAll() {
        List<MovieResponse> result = new ArrayList<>();
        for (Movie movie : movieRepository.findAll(Sort.by("id"))) {   // SQL has no order unless you ask: ORDER BY id
            result.add(MovieResponse.from(movie));
        }
        return result;
    }

    public MovieResponse findById(Long id) {
        return MovieResponse.from(findOrThrow(id));
    }

    @Transactional
    public MovieResponse update(Long id, MovieRequest request) {
        Movie movie = findOrThrow(id);   // inside the transaction: a MANAGED entity, Hibernate watches its fields
        // rule: a longer movie must not push any of its shows into the next show (check before changing anything)
        if (request.durationMinutes() > movie.getDurationMinutes()) {
            clashChecker.checkLengthChange(id, request.durationMinutes());
        }
        movie.setTitle(request.title());
        movie.setLanguage(request.language());
        movie.setDurationMinutes(request.durationMinutes());
        movie.setGenre(request.genre());
        // no save(): at commit Hibernate compares the fields with what it loaded and runs the UPDATE (dirty checking)
        return MovieResponse.from(movie);
    }

    @Transactional
    public void delete(Long id) {
        if (!movieRepository.existsById(id)) {
            throw new MovieNotFoundException(id);
        }
        // rule: block the delete while shows still point to this movie (no orphan shows)
        long showCount = showRepository.countByMovieId(id);   // SELECT count(*), no rows loaded
        if (showCount > 0) {
            throw new ConflictException("Cannot delete movie " + id + ": it has " + showCount
                    + " show(s). Delete them first.");
        }
        movieRepository.deleteById(id);
    }

    private Movie findOrThrow(Long id) {
        return movieRepository.findById(id)
                .orElseThrow(() -> new MovieNotFoundException(id));
    }
}