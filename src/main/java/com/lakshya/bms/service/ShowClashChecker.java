package com.lakshya.bms.service;

import java.time.LocalDateTime;
import java.util.Optional;

import org.springframework.stereotype.Component;

import com.lakshya.bms.entity.Screen;
import com.lakshya.bms.entity.Show;
import com.lakshya.bms.exception.ConflictException;
import com.lakshya.bms.repository.ShowRepository;

// one place for the "no two shows at once on one screen" rule, used by ShowService and MovieService
@Component
public class ShowClashChecker {
    // gap the screen needs after a show (cleaning, people walking out) before the next one can start
    private static final int CLEANING_BUFFER_MINUTES = 20;

    private final ShowRepository showRepository;

    public ShowClashChecker(ShowRepository showRepository) {
        this.showRepository = showRepository;
    }

    // a show that is in the way: its id and when it runs
    private record Clash(Long showId, LocalDateTime start, LocalDateTime end) {
        String describe() {
            return "show " + showId + " from " + start + " to " + end
                    + " (shows need a " + CLEANING_BUFFER_MINUTES + " min gap)";
        }
    }

    // a brand new show: does it clash with any show already on this screen?
    public void checkNewShow(Screen screen, LocalDateTime start, LocalDateTime end) {
        Optional<Clash> clash = findClash(screen.getId(), start, end, null, null, 0);
        if (clash.isPresent()) {
            throw new ConflictException(where(screen) + " already has " + clash.get().describe());
        }
    }

    // a movie is getting longer: would any of its shows run into the next show on the same screen?
    public void checkLengthChange(Long movieId, int newDuration) {
        for (Show show : showRepository.findByMovieIdOrderByStartTime(movieId)) {
            LocalDateTime start = show.getStartTime();
            LocalDateTime end = start.plusMinutes(newDuration);
            Optional<Clash> clash = findClash(show.getScreen().getId(), start, end, show.getId(), movieId, newDuration);
            if (clash.isPresent()) {
                throw new ConflictException("Cannot change length of movie " + movieId + " to " + newDuration
                        + " min: its show " + show.getId() + " on " + where(show.getScreen())
                        + " would clash with " + clash.get().describe());
            }
        }
    }

    // "Screen 1, PVR Orion Mall" (the screen's theatre must already be loaded)
    private static String where(Screen screen) {
        return screen.getName() + ", " + screen.getTheatre().getName();
    }

    // skipShowId: the show being checked (it can't clash with itself)
    // changingMovieId + newDuration: that movie's shows must use the NEW length, others use the stored one
    private Optional<Clash> findClash(Long screenId, LocalDateTime start, LocalDateTime end,
                                      Long skipShowId, Long changingMovieId, int newDuration) {
        for (Show other : showRepository.findByScreenId(screenId)) {
            if (other.getId().equals(skipShowId)) {
                continue;
            }
            int otherDuration = other.getMovie().getId().equals(changingMovieId)
                    ? newDuration
                    : other.getMovie().getDurationMinutes();   // movie already loaded by @EntityGraph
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
}
