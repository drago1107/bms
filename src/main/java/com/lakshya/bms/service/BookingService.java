package com.lakshya.bms.service;

import java.time.Clock;
import java.time.ZoneId;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Collectors;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.lakshya.bms.dto.BookingRequest;
import com.lakshya.bms.dto.BookingResponse;
import com.lakshya.bms.dto.ShowSeatMapResponse;
import com.lakshya.bms.entity.Booking;
import com.lakshya.bms.entity.Screen;
import com.lakshya.bms.entity.Seat;
import com.lakshya.bms.entity.Show;
import com.lakshya.bms.exception.BadRequestException;
import com.lakshya.bms.exception.BookingNotFoundException;
import com.lakshya.bms.exception.ConflictException;
import com.lakshya.bms.exception.SeatNotFoundException;
import com.lakshya.bms.exception.ShowNotFoundException;
import com.lakshya.bms.repository.BookingRepository;
import com.lakshya.bms.repository.BookingSeatRepository;
import com.lakshya.bms.repository.SeatRepository;
import com.lakshya.bms.repository.ShowRepository;

@Service
public class BookingService {
    private final BookingRepository bookingRepository;
    private final BookingSeatRepository bookingSeatRepository;
    private final ShowRepository showRepository;
    private final SeatRepository seatRepository;
    private final Clock clock;

    public BookingService(BookingRepository bookingRepository, BookingSeatRepository bookingSeatRepository,
                          ShowRepository showRepository, SeatRepository seatRepository, Clock clock) {
        this.bookingRepository = bookingRepository;
        this.bookingSeatRepository = bookingSeatRepository;
        this.showRepository = showRepository;
        this.seatRepository = seatRepository;
        this.clock = clock;
    }

    // book seats for a show: all of them or none
    @Transactional
    public BookingResponse create(Long showId, BookingRequest request) {
        Show show = showRepository.findWithDetailsById(showId)   // with screen, theatre and prices
                .orElseThrow(() -> new ShowNotFoundException(showId));
        checkNotStarted(show);                                    // rule: no bookings once the show has started
        List<Seat> seats = findRequestedSeats(show, request.seatIds());   // rule: real seats of THIS screen
        checkNotBooked(show, seats);                              // rule: each seat once per show (friendly message)

        Booking booking = new Booking(show, request.customerName().strip(), clock.instant());
        for (Seat seat : seats) {
            booking.addSeat(seat, show.getPrices().get(seat.getSeatType()));   // copy today's price into the booking
        }
        // cascade: one INSERT for the booking, then one per seat. If another request booked one of these seats
        // a moment ago, UNIQUE (show_id, seat_id) fails here -> DataIntegrityViolationException -> 409
        return BookingResponse.from(bookingRepository.save(booking));
    }

    public BookingResponse findById(Long id) {
        return bookingRepository.findWithDetailsById(id)
                .map(BookingResponse::from)
                .orElseThrow(() -> new BookingNotFoundException(id));
    }

    // every seat of the show's screen, each marked available or not
    public ShowSeatMapResponse getShowSeatMap(Long showId) {
        Show show = showRepository.findWithDetailsById(showId)
                .orElseThrow(() -> new ShowNotFoundException(showId));
        Screen screen = show.getScreen();
        List<Seat> seats = seatRepository.findLayout(screen.getId());   // sorted A-1, A-2, ...
        Set<Long> booked = bookingSeatRepository.findBookedSeatIds(showId);

        Map<String, List<ShowSeatMapResponse.SeatStatus>> seatsByRow = seats.stream()
                .collect(Collectors.groupingBy(
                        Seat::getRowLabel,
                        LinkedHashMap::new,
                        Collectors.mapping(seat -> new ShowSeatMapResponse.SeatStatus(
                                seat.getId(), seat.getSeatNumber(), seat.getSeatType(),
                                !booked.contains(seat.getId())),
                                Collectors.toList())));
        List<ShowSeatMapResponse.Row> rows = seatsByRow.entrySet().stream()
                .map(entry -> new ShowSeatMapResponse.Row(entry.getKey(), entry.getValue()))
                .toList();

        ZoneId zone = screen.getTheatre().getZoneId();
        return new ShowSeatMapResponse(showId, screen.getId(), show.getStartTime().atZone(zone).toOffsetDateTime(),
                new EnumMap<>(show.getPrices()), seats.size(), seats.size() - booked.size(), rows);
    }

    private void checkNotStarted(Show show) {
        ZoneId zone = show.getScreen().getTheatre().getZoneId();
        if (!show.getStartTime().atZone(zone).toInstant().isAfter(clock.instant())) {
            throw new ConflictException("Show " + show.getId() + " has already started; bookings are closed");
        }
    }

    // the seats must exist, be listed once, and belong to the screen the show runs on
    private List<Seat> findRequestedSeats(Show show, List<Long> seatIds) {
        Set<Long> wanted = new HashSet<>(seatIds);
        if (wanted.size() < seatIds.size()) {
            throw new BadRequestException("seatIds has the same seat more than once");
        }
        List<Seat> seats = seatRepository.findAllById(wanted);   // one query: WHERE id IN (...)
        if (seats.size() < wanted.size()) {
            Set<Long> missing = new TreeSet<>(wanted);   // TreeSet: sorted, for a readable message
            seats.forEach(seat -> missing.remove(seat.getId()));
            throw new SeatNotFoundException(missing);
        }
        Screen screen = show.getScreen();
        List<String> elsewhere = seats.stream()
                .filter(seat -> !seat.getScreen().getId().equals(screen.getId()))   // getId() on a proxy: no query
                .map(seat -> String.valueOf(seat.getId()))
                .sorted()
                .toList();
        if (!elsewhere.isEmpty()) {
            throw new BadRequestException("Seats " + elsewhere + " are not in " + screen.getName() + ", "
                    + screen.getTheatre().getName() + " (where show " + show.getId() + " runs)");
        }
        return seats;
    }

    // a check BEFORE inserting, for a clear message. The UNIQUE constraint is the real guarantee
    private void checkNotBooked(Show show, List<Seat> seats) {
        Set<Long> booked = bookingSeatRepository.findBookedSeatIds(show.getId());
        List<String> taken = seats.stream()
                .filter(seat -> booked.contains(seat.getId()))
                .sorted(Seat.DISPLAY_ORDER)
                .map(Seat::getLabel)
                .toList();
        if (!taken.isEmpty()) {
            throw new ConflictException("Seats " + String.join(", ", taken) + " are already booked for show "
                    + show.getId());
        }
    }
}