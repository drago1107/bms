package com.lakshya.bms.service;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

import org.springframework.stereotype.Service;

import com.lakshya.bms.dto.ShowRequest;
import com.lakshya.bms.dto.ShowResponse;
import com.lakshya.bms.entity.Movie;
import com.lakshya.bms.entity.Show;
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

    public ShowResponse create(Long movieId, ShowRequest request) {
        Movie movie = findMovieOrThrow(movieId);   // rule: a show needs a real movie
        LocalDateTime start = request.startTime();
        LocalDateTime end = start.plusMinutes(movie.getDurationMinutes());
        clashChecker.checkNewShow(request.theatre(), start, end);   // rule: no two shows at once in one theatre
        Show show = new Show(movie, request.theatre(), start, request.price());
        return ShowResponse.from(showRepository.save(show));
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

    public void delete(Long id) {
        if (!showRepository.existsById(id)) {
            throw new ShowNotFoundException(id);
        }
        showRepository.deleteById(id);
    }

    private Movie findMovieOrThrow(Long movieId) {
        return movieRepository.findById(movieId)
                .orElseThrow(() -> new MovieNotFoundException(movieId));
    }
}