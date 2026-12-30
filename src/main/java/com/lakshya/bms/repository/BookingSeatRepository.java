package com.lakshya.bms.repository;

import java.util.Set;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.lakshya.bms.entity.BookingSeat;

public interface BookingSeatRepository extends JpaRepository<BookingSeat, Long> {

    // ids of the seats already booked for a show. bs.seat.id reads the seat_id column: no join to seats
    @Query("select bs.seat.id from BookingSeat bs where bs.show.id = :showId")
    Set<Long> findBookedSeatIds(@Param("showId") Long showId);
}