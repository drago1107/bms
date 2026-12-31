package com.lakshya.bms.service;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.lakshya.bms.dto.SeatLayoutRequest;
import com.lakshya.bms.dto.SeatMapResponse;
import com.lakshya.bms.dto.SeatResponse;
import com.lakshya.bms.dto.SeatRowRequest;
import com.lakshya.bms.dto.SeatRowResponse;
import com.lakshya.bms.entity.Screen;
import com.lakshya.bms.entity.Seat;
import com.lakshya.bms.entity.SeatType;
import com.lakshya.bms.exception.BadRequestException;
import com.lakshya.bms.exception.ConflictException;
import com.lakshya.bms.exception.ScreenNotFoundException;
import com.lakshya.bms.repository.ScreenRepository;
import com.lakshya.bms.repository.SeatRepository;

@Service
public class SeatService {
    private final SeatRepository seatRepository;
    private final ScreenRepository screenRepository;

    public SeatService(SeatRepository seatRepository, ScreenRepository screenRepository) {
        this.seatRepository = seatRepository;
        this.screenRepository = screenRepository;
    }

    // create every seat of a screen in one go: all rows or none
    @Transactional
    public SeatMapResponse createLayout(Long screenId, SeatLayoutRequest request) {
        // locked: a second layout request for this screen waits here until we commit, then sees our seats
        Screen screen = screenRepository.findAndLockById(screenId)
                .orElseThrow(() -> new ScreenNotFoundException(screenId));
        // rule: a layout is set once. Bookings will point to seats, so changing seats later needs its own design
        if (seatRepository.existsByScreenId(screenId)) {
            throw new ConflictException("Screen " + screenId + " already has a seat layout");
        }
        Set<String> seenRows = new HashSet<>();
        List<Seat> seats = new ArrayList<>();
        for (SeatRowRequest row : request.rows()) {
            if (!seenRows.add(row.label())) {   // add() returns false if the label was already there
                throw new BadRequestException("Row " + row.label() + " appears more than once");
            }
            for (int number = 1; number <= row.seats(); number++) {
                seats.add(new Seat(screen, row.label(), number, row.type()));
            }
        }
        seatRepository.saveAll(seats);   // INSERTs go out in batches of 50 (see application.properties)
        return toSeatMap(screenId, seatRepository.findLayout(screenId));   // re-read in display order
    }

    public SeatMapResponse getSeatMap(Long screenId) {
        if (!screenRepository.existsById(screenId)) {
            throw new ScreenNotFoundException(screenId);
        }
        return toSeatMap(screenId, seatRepository.findLayout(screenId));
    }

    // seats are already sorted (row, then number); group them for the response
    private SeatMapResponse toSeatMap(Long screenId, List<Seat> seats) {
        // row label -> that row's seats. LinkedHashMap keeps the rows in the order they arrive (sorted)
        Map<String, List<SeatResponse>> seatsByRow = seats.stream()
                .collect(Collectors.groupingBy(
                        Seat::getRowLabel,
                        LinkedHashMap::new,
                        Collectors.mapping(SeatResponse::from, Collectors.toList())));

        List<SeatRowResponse> rows = seatsByRow.entrySet().stream()
                .map(entry -> new SeatRowResponse(entry.getKey(), entry.getValue()))
                .toList();

        // seat type -> how many. EnumMap keeps the enum's order: CLASSIC, PRIME, RECLINER
        Map<SeatType, Long> seatsByType = seats.stream()
                .collect(Collectors.groupingBy(
                        Seat::getSeatType,
                        () -> new EnumMap<>(SeatType.class),
                        Collectors.counting()));

        return new SeatMapResponse(screenId, seats.size(), seatsByType, rows);
    }
}