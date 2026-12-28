package com.lakshya.bms.dto;

import java.util.List;
import java.util.Map;

import com.lakshya.bms.entity.SeatType;

// what the seat-selection page needs: totals, counts per type, and every row in order
public record SeatMapResponse(Long screenId, int totalSeats, Map<SeatType, Long> seatsByType,
                              List<SeatRowResponse> rows) {}