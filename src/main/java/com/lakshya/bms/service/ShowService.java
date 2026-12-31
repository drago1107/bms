package com.lakshya.bms.service;

import java.time.Clock;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.EnumSet;
import java.util.Set;


import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.lakshya.bms.dto.ShowRequest;
import com.lakshya.bms.dto.ShowResponse;
import com.lakshya.bms.entity.Movie;
import com.lakshya.bms.entity.Screen;
import com.lakshya.bms.entity.Show;
import com.lakshya.bms.entity.Theatre;
import com.lakshya.bms.exception.ConflictException;
import com.lakshya.bms.exception.MovieNotFoundException;
import com.lakshya.bms.exception.ScreenNotFoundException;
import com.lakshya.bms.exception.ShowNotFoundException;
import com.lakshya.bms.repository.BookingRepository;
import com.lakshya.bms.repository.MovieRepository;
import com.lakshya.bms.repository.ScreenRepository;
import com.lakshya.bms.repository.ShowRepository;
import com.lakshya.bms.dto.ShowPricesRequest;
import com.lakshya.bms.entity.SeatType;
import com.lakshya.bms.exception.BadRequestException;
import com.lakshya.bms.repository.SeatRepository;

@Service
public class ShowService {
    private final ShowRepository showRepository;
    private final MovieRepository movieRepository;
    private final ScreenRepository screenRepository;
    private final SeatRepository seatRepository;
    private final BookingRepository bookingRepository;
    private final ShowClashChecker clashChecker;
    private final Clock clock;

    public ShowService(ShowRepository showRepository, MovieRepository movieRepository,
                       ScreenRepository screenRepository, SeatRepository seatRepository,
                       BookingRepository bookingRepository, ShowClashChecker clashChecker, Clock clock) {
        this.showRepository = showRepository;
        this.movieRepository = movieRepository;
        this.screenRepository = screenRepository;
        this.seatRepository = seatRepository;
        this.bookingRepository = bookingRepository;
        this.clashChecker = clashChecker;
        this.clock = clock;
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
        // lock every screen of the batch BEFORE creating anything, smallest id first.
        // If each batch locked screens in its own order, batch 1 (screens 1, 2) and batch 2 (screens 2, 1)
        // could each hold one lock and wait for the other's forever: a deadlock
        requests.stream()
                .map(ShowRequest::screenId)
                .distinct()
                .sorted()
                .forEach(this::lockScreen);
        List<ShowResponse> result = new ArrayList<>();
        for (int i = 0; i < requests.size(); i++) {
            try {
                result.add(ShowResponse.from(createShow(movie, requests.get(i))));
            } catch (ConflictException e) {
                // say WHICH show in the batch failed; the exception still escapes, so everything rolls back
                throw new ConflictException("shows[" + i + "]: " + e.getMessage());
            } catch (BadRequestException e) {
                throw new BadRequestException("shows[" + i + "]: " + e.getMessage());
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
        Show show = showRepository.findWithDetailsById(id)
                .orElseThrow(() -> new ShowNotFoundException(id));
        return ShowResponse.from(show);
    }

    // replace a show's prices. No save(): the show is managed, so dirty checking writes the changes at commit
    @Transactional
    public ShowResponse updatePrices(Long id, ShowPricesRequest request) {
        Show show = showRepository.findWithDetailsById(id)
                .orElseThrow(() -> new ShowNotFoundException(id));
        checkPricesMatchSeats(show.getScreen(), request.prices().keySet());
        show.replacePrices(request.prices());
        return ShowResponse.from(show);
    }

    @Transactional
    public void delete(Long id) {
        if (!showRepository.existsById(id)) {
            throw new ShowNotFoundException(id);
        }
        long bookings = bookingRepository.countByShowId(id);   // rule: people have tickets for it
        if (bookings > 0) {
            throw new ConflictException("Show " + id + " has " + bookings + " booking(s); it cannot be deleted");
        }
        showRepository.deleteById(id);
    }

    // one show: find its screen, clash check, then insert. Used by create and createBatch
    private Show createShow(Movie movie, ShowRequest request) {
        // rule: a show needs a real screen. Locked: another show for this screen waits until we commit,
        // so its clash check sees our show (locking a row we already hold is instant)
        Screen screen = lockScreen(request.screenId());
        LocalDateTime start = request.startTime();
        checkStartTime(start, screen.getTheatre());   // rule: a real, future moment in the theatre's time zone
        LocalDateTime end = start.plusMinutes(movie.getDurationMinutes());
        checkPricesMatchSeats(screen, request.prices().keySet());   // rule: one price per seat type on the screen
        clashChecker.checkNewShow(screen, start, end);   // rule: no two shows at once on one screen
        return showRepository.save(new Show(movie, screen, start, request.prices()));
    }

    // startTime is the theatre's local time. It must map to exactly ONE moment in its zone, and be in the future there
    private void checkStartTime(LocalDateTime start, Theatre theatre) {
        ZoneId zone = theatre.getZoneId();
        List<ZoneOffset> offsets = zone.getRules().getValidOffsets(start);   // usually 1
        if (offsets.isEmpty()) {
            // daylight saving starts: e.g. in New York the clock jumps from 01:59 to 03:00
            throw new BadRequestException("startTime " + start + " does not exist in " + zone
                    + ": the clocks jump forward that night");
        }
        if (offsets.size() > 1) {
            // daylight saving ends: 01:00-01:59 happens twice, so we can't tell which one is meant
            throw new BadRequestException("startTime " + start + " happens twice in " + zone
                    + ": the clocks go back that night, pick another time");
        }
        if (!start.atZone(zone).toInstant().isAfter(clock.instant())) {
            throw new BadRequestException("startTime " + start + " has already passed at " + theatre.getName()
                    + " (" + zone + ")");
        }
    }

    // the prices must cover exactly the seat types this screen has: none missing, none extra
    private void checkPricesMatchSeats(Screen screen, Set<SeatType> priced) {
        String where = screen.getName() + ", " + screen.getTheatre().getName();
        Set<SeatType> onScreen = seatRepository.findSeatTypesByScreenId(screen.getId());
        if (onScreen.isEmpty()) {
            // the screen's state is the problem, not the request: once seats are added, the same request works -> 409
            throw new ConflictException(where + " has no seat layout yet; add seats before scheduling shows");
        }
        Set<SeatType> missing = EnumSet.copyOf(onScreen);
        missing.removeAll(priced);
        if (!missing.isEmpty()) {
            throw new BadRequestException("prices missing for " + missing + ": " + where + " has those seats");
        }
        Set<SeatType> extra = EnumSet.copyOf(priced);
        extra.removeAll(onScreen);
        if (!extra.isEmpty()) {
            throw new BadRequestException(where + " has no " + extra + " seats; remove those prices");
        }
    }

    // lock the screen row (see ScreenRepository.findAndLockById)
    private Screen lockScreen(Long screenId) {
        return screenRepository.findAndLockById(screenId)
                .orElseThrow(() -> new ScreenNotFoundException(screenId));
    }
    
    private Movie findMovieOrThrow(Long movieId) {
        return movieRepository.findById(movieId)
                .orElseThrow(() -> new MovieNotFoundException(movieId));
    }
}