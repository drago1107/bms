package com.lakshya.bms.service;

import java.util.ArrayList;
import java.util.Comparator;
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

    public ShowService(ShowRepository showRepository, MovieRepository movieRepository) {
        this.showRepository = showRepository;
        this.movieRepository = movieRepository;
    }

    public ShowResponse create(Long movieId, ShowRequest request) {
        Movie movie = findMovieOrThrow(movieId);   // rule: a show needs a real movie
        Show show = new Show(movieId, request.theatre(), request.startTime(), request.price());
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

    private Show findOrThrow(Long id) {
        return showRepository.findById(id)
                .orElseThrow(() -> new ShowNotFoundException(id));
    }

    private Movie findMovieOrThrow(Long movieId) {
        return movieRepository.findById(movieId)
                .orElseThrow(() -> new MovieNotFoundException(movieId));
    }
}