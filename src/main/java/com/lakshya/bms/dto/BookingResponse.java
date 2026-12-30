package com.lakshya.bms.dto;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.Comparator;
import java.util.List;

import com.lakshya.bms.entity.Booking;
import com.lakshya.bms.entity.BookingSeat;
import com.lakshya.bms.entity.Screen;
import com.lakshya.bms.entity.Seat;
import com.lakshya.bms.entity.SeatType;
import com.lakshya.bms.entity.Show;
import com.lakshya.bms.entity.Theatre;

// the ticket
public record BookingResponse(Long id, Long showId, String movieTitle, String theatreName, String screenName,
                              OffsetDateTime startsAt, String customerName, Instant bookedAt,
                              List<BookedSeat> seats, BigDecimal totalAmount) {

    // a record inside a record: only used here, so it lives here
    public record BookedSeat(Long seatId, String label, SeatType type, BigDecimal price) {}

    // needs the show, movie, screen, theatre and seats loaded (see BookingRepository.findWithDetailsById)
    public static BookingResponse from(Booking booking) {
        Show show = booking.getShow();
        Screen screen = show.getScreen();
        Theatre theatre = screen.getTheatre();
        List<BookedSeat> seats = booking.getSeats().stream()
                .sorted(Comparator.comparing(BookingSeat::getSeat, Seat.DISPLAY_ORDER))   // A-1, A-2, ... not by id
                .map(bs -> new BookedSeat(bs.getSeat().getId(), bs.getSeat().getLabel(),
                        bs.getSeat().getSeatType(), bs.getPrice()))
                .toList();
        return new BookingResponse(
                booking.getId(),
                show.getId(),
                show.getMovie().getTitle(),
                theatre.getName(),
                screen.getName(),
                show.getStartTime().atZone(theatre.getZoneId()).toOffsetDateTime(),
                booking.getCustomerName(),
                booking.getBookedAt(),
                seats,
                booking.getTotalAmount());
    }
}