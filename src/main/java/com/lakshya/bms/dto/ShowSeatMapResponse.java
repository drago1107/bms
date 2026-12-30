package com.lakshya.bms.dto;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;

import com.lakshya.bms.entity.SeatType;

// the seat-selection page for ONE show: prices, how many seats are left, and every seat with available true/false
public record ShowSeatMapResponse(Long showId, Long screenId, OffsetDateTime startsAt,
                                  Map<SeatType, BigDecimal> prices, int totalSeats, int availableSeats,
                                  List<Row> rows) {

    public record Row(String label, List<SeatStatus> seats) {}

    public record SeatStatus(Long id, int number, SeatType type, boolean available) {}
}