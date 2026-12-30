package com.lakshya.bms.repository;

import java.util.List;
import java.util.Set;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.lakshya.bms.entity.Seat;
import com.lakshya.bms.entity.SeatType;

public interface SeatRepository extends JpaRepository<Seat, Long> {

    boolean existsByScreenId(Long screenId);

    // a method name can't say "order by the label's length", so we write the query ourselves (JPQL)
    // length first: A, B, ... Z, then AA, AB (plain text order would put AA right after A)
    @Query("select s from Seat s where s.screen.id = :screenId "
            + "order by length(s.rowLabel), s.rowLabel, s.seatNumber")
    List<Seat> findLayout(@Param("screenId") Long screenId);

    // which seat types a screen has, e.g. [CLASSIC, RECLINER]. Empty = no layout yet
    @Query("select distinct s.seatType from Seat s where s.screen.id = :screenId")
    Set<SeatType> findSeatTypesByScreenId(@Param("screenId") Long screenId);
}