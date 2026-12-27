package com.lakshya.bms.service;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

import org.springframework.stereotype.Service;

import com.lakshya.bms.dto.ShowRequest;
import com.lakshya.bms.dto.ShowResponse;
import com.lakshya.bms.entity.Movie;
import com.lakshya.bms.entity.Show;
import com.lakshya.bms.exception.ConflictException;
import com.lakshya.bms.exception.MovieNotFoundException;
import com.lakshya.bms.exception.ShowNotFoundException;
import com.lakshya.bms.repository.MovieRepository;
import com.lakshya.bms.repository.ShowRepository;

@Service
public class ShowService {
    // gap the screen needs after a show (cleaning, people walking out) before the next one can start
    private static final int CLEANING_BUFFER_MINUTES = 20;
    private final ShowRepository showRepository;
    private final MovieRepository movieRepository;

    public ShowService(ShowRepository showRepository, MovieRepository movieRepository) {
        this.showRepository = showRepository;
        this.movieRepository = movieRepository;
    }

    public ShowResponse create(Long movieId, ShowRequest request) {
        Movie movie = findMovieOrThrow(movieId);   // rule: a show needs a real movie
        LocalDateTime start = request.startTime();
        LocalDateTime end = start.plusMinutes(movie.getDurationMinutes());
        checkNoClash(request.theatre(), start, end);   // rule: no two shows at once in one theatre
        Show show = new Show(movieId, request.theatre(), start, request.price());
        return ShowResponse.from(showRepository.save(show), movie);
    }

    public List<ShowResponse> findByMovie(Long movieId) {
        Movie movie = findMovieOrThrow(movieId);
        List<ShowResponse> result = new ArrayList<>();
        for (Show show : showRepository.findByMovieId(movieId)) {
            result.add(ShowResponse.from(show, movie));
        }
        result.sort(Comparator.comparing(ShowResponse::startTime));   // earliest show first
        return result;
    }

    public ShowResponse findById(Long id) {
        Show show = findOrThrow(id);
        Movie movie = findMovieOrThrow(show.getMovieId());
        return ShowResponse.from(show, movie);
    }

    public void delete(Long id) {
        if (!showRepository.existsById(id)) {
            throw new ShowNotFoundException(id);
        }
        showRepository.deleteById(id);
    }

    private void checkNoClash(String theatre, LocalDateTime start, LocalDateTime end) {
        for (Show other : showRepository.findByTheatre(theatre)) {
            LocalDateTime otherStart = other.getStartTime();
            LocalDateTime otherEnd = otherStart.plusMinutes(findMovieOrThrow(other.getMovieId()).getDurationMinutes());
            // each show blocks the screen until its end + buffer;
            // two blocks overlap when each one starts before the other one's block ends
            if (start.isBefore(otherEnd.plusMinutes(CLEANING_BUFFER_MINUTES))
                    && otherStart.isBefore(end.plusMinutes(CLEANING_BUFFER_MINUTES))) {
                throw new ConflictException("Theatre " + theatre + " already has show " + other.getId()
                        + " from " + otherStart + " to " + otherEnd
                        + " (shows need a " + CLEANING_BUFFER_MINUTES + " min gap)");
            }
        }
    }

    private Show findOrThrow(Long id) {
        return showRepository.findById(id)
                .orElseThrow(() -> new ShowNotFoundException(id));
    }

    private Movie findMovieOrThrow(Long movieId) {
        return movieRepository.findById(movieId)
                .orElseThrow(() -> new MovieNotFoundException(movieId));
    }
}