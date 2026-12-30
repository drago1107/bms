package com.lakshya.bms.repository;

import java.util.Optional;

import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

import com.lakshya.bms.entity.Booking;

public interface BookingRepository extends JpaRepository<Booking, Long> {

    // a booking with everything the ticket shows: the show, its movie, screen and theatre, and every seat
    @EntityGraph(attributePaths = {"show", "show.movie", "show.screen", "show.screen.theatre", "seats", "seats.seat"})
    Optional<Booking> findWithDetailsById(Long id);

    // SELECT count(*) ... WHERE show_id = ?   (a show with bookings can't be deleted)
    long countByShowId(Long showId);
}