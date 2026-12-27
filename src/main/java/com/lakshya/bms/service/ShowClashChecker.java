package com.lakshya.bms.service;

import java.time.LocalDateTime;
import java.util.Optional;

import org.springframework.stereotype.Component;

import com.lakshya.bms.entity.Show;
import com.lakshya.bms.exception.ConflictException;
import com.lakshya.bms.exception.MovieNotFoundException;
import com.lakshya.bms.repository.MovieRepository;
import com.lakshya.bms.repository.ShowRepository;

// one place for the "no two shows at once in one theatre" rule, used by ShowService and MovieService
@Component
public class ShowClashChecker {
    // gap the screen needs after a show (cleaning, people walking out) before the next one can start
    private static final int CLEANING_BUFFER_MINUTES = 20;

    private final ShowRepository showRepository;
    private final MovieRepository movieRepository;

    public ShowClashChecker(ShowRepository showRepository, MovieRepository movieRepository) {
        this.showRepository = showRepository;
        this.movieRepository = movieRepository;
    }

    // a show that is in the way: its id and when it runs
    private record Clash(Long showId, LocalDateTime start, LocalDateTime end) {
        String describe() {
            return "show " + showId + " from " + start + " to " + end
                    + " (shows need a " + CLEANING_BUFFER_MINUTES + " min gap)";
        }
    }

    // a brand new show: does it clash with any show already in this theatre?
    public void checkNewShow(String theatre, LocalDateTime start, LocalDateTime end) {
        Optional<Clash> clash = findClash(theatre, start, end, null, null, 0);
        if (clash.isPresent()) {
            throw new ConflictException("Theatre " + theatre + " already has " + clash.get().describe());
        }
    }

    // a movie is getting longer: would any of its shows run into the next show?
    public void checkLengthChange(Long movieId, int newDuration) {
        for (Show show : showRepository.findByMovieId(movieId)) {
            LocalDateTime start = show.getStartTime();
            LocalDateTime end = start.plusMinutes(newDuration);
            Optional<Clash> clash = findClash(show.getTheatre(), start, end, show.getId(), movieId, newDuration);
            if (clash.isPresent()) {
                throw new ConflictException("Cannot change length of movie " + movieId + " to " + newDuration
                        + " min: its show " + show.getId() + " at " + show.getTheatre()
                        + " would clash with " + clash.get().describe());
            }
        }
    }

    // skipShowId: the show being checked (it can't clash with itself)
    // changingMovieId + newDuration: that movie's shows must use the NEW length, others use the stored one
    private Optional<Clash> findClash(String theatre, LocalDateTime start, LocalDateTime end,
                                      Long skipShowId, Long changingMovieId, int newDuration) {
        for (Show other : showRepository.findByTheatre(theatre)) {
            if (other.getId().equals(skipShowId)) {
                continue;
            }
            int otherDuration = other.getMovieId().equals(changingMovieId)
                    ? newDuration
                    : durationOf(other.getMovieId());
            LocalDateTime otherStart = other.getStartTime();
            LocalDateTime otherEnd = otherStart.plusMinutes(otherDuration);
            // each show blocks the screen until its end + buffer;
            // two blocks overlap when each one starts before the other one's block ends
            if (start.isBefore(otherEnd.plusMinutes(CLEANING_BUFFER_MINUTES))
                    && otherStart.isBefore(end.plusMinutes(CLEANING_BUFFER_MINUTES))) {
                return Optional.of(new Clash(other.getId(), otherStart, otherEnd));
            }
        }
        return Optional.empty();
    }

    private int durationOf(Long movieId) {
        return movieRepository.findById(movieId)
                .orElseThrow(() -> new MovieNotFoundException(movieId))
                .getDurationMinutes();
    }
}