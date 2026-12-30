package com.lakshya.bms.controller;

import java.net.URI;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

import com.lakshya.bms.dto.BookingRequest;
import com.lakshya.bms.dto.BookingResponse;
import com.lakshya.bms.dto.ShowSeatMapResponse;
import com.lakshya.bms.service.BookingService;

import jakarta.validation.Valid;

@RestController
public class BookingController {
    private final BookingService bookingService;

    public BookingController(BookingService bookingService) {
        this.bookingService = bookingService;
    }

    // the seat-selection page: which seats of this show are still free
    @GetMapping("/shows/{showId}/seats")
    public ShowSeatMapResponse getShowSeatMap(@PathVariable Long showId) {
        return bookingService.getShowSeatMap(showId);
    }

    @PostMapping("/shows/{showId}/bookings")
    public ResponseEntity<BookingResponse> create(@PathVariable Long showId,
                                                  @Valid @RequestBody BookingRequest request) {
        BookingResponse created = bookingService.create(showId, request);
        return ResponseEntity.created(URI.create("/bookings/" + created.id())).body(created);
    }

    @GetMapping("/bookings/{id}")
    public BookingResponse findById(@PathVariable Long id) {
        return bookingService.findById(id);
    }
}