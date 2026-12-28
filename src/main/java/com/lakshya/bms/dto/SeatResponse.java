package com.lakshya.bms.dto;

import com.lakshya.bms.entity.Seat;
import com.lakshya.bms.entity.SeatType;

public record SeatResponse(Long id, int number, SeatType type) {

    public static SeatResponse from(Seat seat) {
        return new SeatResponse(seat.getId(), seat.getSeatNumber(), seat.getSeatType());
    }
}