package com.lakshya.bms.dto;

import java.util.List;

public record SeatRowResponse(String label, List<SeatResponse> seats) {}