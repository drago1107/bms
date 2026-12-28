package com.lakshya.bms.controller;

import java.net.URI;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

import com.lakshya.bms.dto.SeatLayoutRequest;
import com.lakshya.bms.dto.SeatMapResponse;
import com.lakshya.bms.service.SeatService;

import jakarta.validation.Valid;

@RestController
public class SeatController {
    private final SeatService seatService;

    public SeatController(SeatService seatService) {
        this.seatService = seatService;
    }

    // the seat layout of a screen is created once, as a whole
    @PostMapping("/screens/{screenId}/seats")
    public ResponseEntity<SeatMapResponse> createLayout(@PathVariable Long screenId,
                                                        @Valid @RequestBody SeatLayoutRequest request) {
        SeatMapResponse created = seatService.createLayout(screenId, request);
        return ResponseEntity.created(URI.create("/screens/" + screenId + "/seats")).body(created);
    }

    @GetMapping("/screens/{screenId}/seats")
    public SeatMapResponse getSeatMap(@PathVariable Long screenId) {
        return seatService.getSeatMap(screenId);
    }
}