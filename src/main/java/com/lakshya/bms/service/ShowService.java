package com.lakshya.bms.service;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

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
    private final ShowRepository showRepository;
    private final MovieRepository movieRepository;
    private final ShowClashChecker clashChecker;

    public ShowService(ShowRepository showRepository, MovieRepository movieRepository,
                       ShowClashChecker clashChecker) {
        this.showRepository = showRepository;
        this.movieRepository = movieRepository;
        this.clashChecker = clashChecker;
    }

    @Transactional
    public ShowResponse create(Long movieId, ShowRequest request) {
        Movie movie = findMovieOrThrow(movieId);   // rule: a show needs a real movie
        return ShowResponse.from(createShow(movie, request));
    }

    // all shows or none: if one fails, the transaction rolls back the ones already inserted
    @Transactional
    public List<ShowResponse> createBatch(Long movieId, List<ShowRequest> requests) {
        Movie movie = findMovieOrThrow(movieId);
        List<ShowResponse> result = new ArrayList<>();
        for (int i = 0; i < requests.size(); i++) {
            try {
                result.add(ShowResponse.from(createShow(movie, requests.get(i))));
            } catch (ConflictException e) {
                // say WHICH show in the batch failed; the exception still escapes, so everything rolls back
                throw new ConflictException("shows[" + i + "]: " + e.getMessage());
            }
        }
        return result;
    }

    public List<ShowResponse> findByMovie(Long movieId) {
        if (!movieRepository.existsById(movieId)) {   // missing movie -> 404, not an empty list
            throw new MovieNotFoundException(movieId);
        }
        List<ShowResponse> result = new ArrayList<>();
        for (Show show : showRepository.findByMovieIdOrderByStartTime(movieId)) {   // sorted by the database
            result.add(ShowResponse.from(show));
        }
        return result;
    }

    public ShowResponse findById(Long id) {
        Show show = showRepository.findWithMovieById(id)
                .orElseThrow(() -> new ShowNotFoundException(id));
        return ShowResponse.from(show);
    }

    @Transactional
    public void delete(Long id) {
        if (!showRepository.existsById(id)) {
            throw new ShowNotFoundException(id);
        }
        showRepository.deleteById(id);
    }

    // one show: clash check, then insert. Used by create and createBatch
    private Show createShow(Movie movie, ShowRequest request) {
        LocalDateTime start = request.startTime();
        LocalDateTime end = start.plusMinutes(movie.getDurationMinutes());
        clashChecker.checkNewShow(request.theatre(), start, end);   // rule: no two shows at once in one theatre
        return showRepository.save(new Show(movie, request.theatre(), start, request.price()));
    }

    private Movie findMovieOrThrow(Long movieId) {
        return movieRepository.findById(movieId)
                .orElseThrow(() -> new MovieNotFoundException(movieId));
    }
}